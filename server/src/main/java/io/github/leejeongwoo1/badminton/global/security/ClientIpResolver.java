package io.github.leejeongwoo1.badminton.global.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 요청한 사람의 IP. 운영(Fly.io)은 앞단 프록시가 실제 IP를 헤더(Fly-Client-IP)로 넣어 주므로 그 값을 쓴다.
 * 헤더 이름은 설정(security.client-ip-header)으로만 켠다: 프록시가 없는 곳에서 헤더를 믿으면 누구나 IP를 속일 수 있다.
 */
@Component
public class ClientIpResolver {

    private final String header;

    public ClientIpResolver(@Value("${security.client-ip-header:}") String header) {
        this.header = header;
    }

    public String resolve(HttpServletRequest request) {
        if (!header.isBlank()) {
            String value = request.getHeader(header);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return request.getRemoteAddr();
    }
}
