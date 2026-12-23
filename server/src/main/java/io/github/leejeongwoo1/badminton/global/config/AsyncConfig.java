package io.github.leejeongwoo1.badminton.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** @Async(요청과 별도 스레드에서 실행)를 켠다. 매칭을 응답과 분리해서 돌릴 때 사용 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
