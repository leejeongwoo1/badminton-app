package io.github.leejeongwoo1.badminton.dev;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.auth.AccessTokenIssuer;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.core.type.classreading.SimpleMetadataReaderFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영처럼 프로필 없이 띄우면 봇 기능이 전혀 없어야 한다.
 * (운영 서버는 local 프로필을 켜지 않는다 — 켜는 곳은 build.gradle의 bootRun뿐)
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MatchingTestFixture.class)
class BotDisabledTest {

    @Autowired ApplicationContext context;
    @Autowired Environment environment;
    @Autowired MockMvc mockMvc;
    @Autowired AccessTokenIssuer accessTokenIssuer;
    @Autowired MatchingTestFixture fixture;

    @Test
    void 프로필이_없으면_local이_아니다() {
        assertThat(environment.getActiveProfiles()).doesNotContain("local");
    }

    @Test
    void 프로필이_없으면_봇_빈이_하나도_없다() {
        for (Class<?> type : Set.of(BotController.class, BotService.class, BotRunner.class, BotRegistry.class)) {
            assertThat(context.getBeanNamesForType(type)).as(type.getSimpleName()).isEmpty();
        }
    }

    @Test
    void 프로필이_없으면_봇_API는_로그인해도_404() throws Exception {
        Long gymId = fixture.gym(1);
        String token = "Bearer " + accessTokenIssuer.issue(fixture.user(Gender.MALE, Grade.C));

        mockMvc.perform(post("/api/v1/dev/gyms/{gymId}/bots", gymId).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"count\": 4}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/dev/gyms/{gymId}/bots", gymId).header("Authorization", token))
                .andExpect(status().isNotFound());
    }

    /** dev 패키지에 새 빈을 추가하면서 @Profile("local")을 빠뜨리면 여기서 실패한다 */
    @Test
    void dev_패키지의_모든_빈은_local_프로필_전용이다() throws Exception {
        // 컴포넌트 스캐너는 @Profile로 걸러 버리므로, 클래스 파일의 애너테이션을 직접 읽는다
        var resolver = new PathMatchingResourcePatternResolver();
        var readers = new SimpleMetadataReaderFactory(resolver);
        int beans = 0;
        for (Resource resource : resolver.getResources(
                "classpath*:io/github/leejeongwoo1/badminton/dev/**/*.class")) {
            AnnotationMetadata metadata = readers.getMetadataReader(resource).getAnnotationMetadata();
            if (!metadata.hasMetaAnnotation(Component.class.getName())
                    && !metadata.hasAnnotation(Component.class.getName())) {
                continue;   // DTO·enum·테스트 클래스
            }
            beans++;
            var profile = metadata.getAnnotations().get(Profile.class);
            assertThat(profile.isPresent()).as(metadata.getClassName() + "에 @Profile이 없음").isTrue();
            assertThat(profile.getStringArray("value")).as(metadata.getClassName()).containsExactly("local");
        }
        assertThat(beans).isGreaterThanOrEqualTo(4);
    }
}
