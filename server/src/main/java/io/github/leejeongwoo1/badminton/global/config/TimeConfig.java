package io.github.leejeongwoo1.badminton.global.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling   // @Scheduled 작업(자동 체크아웃 등)을 켠다
public class TimeConfig {

    /** 서비스 기준 시간대. 운영 시간 비교 등 "현지 시각"이 필요한 곳은 이 Clock을 쓴다 */
    public static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    @Bean
    public Clock clock() {
        return Clock.system(SERVICE_ZONE);
    }
}
