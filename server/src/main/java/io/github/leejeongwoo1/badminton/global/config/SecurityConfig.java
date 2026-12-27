package io.github.leejeongwoo1.badminton.global.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import io.github.leejeongwoo1.badminton.global.security.JsonAuthErrorHandler;
import io.github.leejeongwoo1.badminton.global.security.JwtProperties;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import io.github.leejeongwoo1.badminton.global.security.ActiveUserTokenValidator;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 인증 설정.
 * - 세션·쿠키를 쓰지 않는다(STATELESS). 매 요청의 Authorization: Bearer {accessToken}만 본다
 * - 회원가입·로그인·토큰 재발급, 체육관 조회(목록·상세·현황, 둘러보기 모드)만 토큰 없이 허용, 나머지는 전부 로그인 필요
 *   (토큰 없는 체육관 조회는 GymReadRateLimit으로 IP당 횟수 제한)
 * - access 토큰은 서버 비밀 키로 서명한 JWT(HS256)
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JsonAuthErrorHandler authErrorHandler)
            throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)          // 쿠키를 안 쓰므로 CSRF 공격 대상이 아님
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/signup", "/api/v1/auth/login", "/api/v1/auth/refresh").permitAll()
                        // 로그인 전 둘러보기: 체육관 조회만 (등록·체크인은 POST라 여기 해당 안 됨)
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/gyms", "/api/v1/gyms/{gymId}", "/api/v1/gyms/{gymId}/status").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/account/delete").permitAll()   // 웹 계정 삭제 페이지 (이메일+비밀번호, 스토어 요건)
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()   // 배포 헬스 체크 (Fly.io)
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o
                        .jwt(Customizer.withDefaults())          // 아래 JwtDecoder로 서명·만료 검증
                        .authenticationEntryPoint(authErrorHandler)
                        .accessDeniedHandler(authErrorHandler))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(authErrorHandler)
                        .accessDeniedHandler(authErrorHandler));
        return http.build();
    }

    @Bean
    public JwtEncoder jwtEncoder(JwtProperties properties) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(secretKey(properties)));
    }

    @Bean
    public JwtDecoder jwtDecoder(JwtProperties properties, UserRepository userRepository) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey(properties))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        // 기본 검사(만료 등) + 탈퇴한 사용자의 토큰 거부
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(), new ActiveUserTokenValidator(userRepository)));
        return decoder;
    }

    private static SecretKey secretKey(JwtProperties properties) {
        return new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}
