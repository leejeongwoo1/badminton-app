package io.github.leejeongwoo1.badminton.gym;

import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@Configuration
@EnableConfigurationProperties(CongestionProperties.class)
public class GymConfig {
}
