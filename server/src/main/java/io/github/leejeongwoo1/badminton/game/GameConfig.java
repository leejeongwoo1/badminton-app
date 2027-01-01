package io.github.leejeongwoo1.badminton.game;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(GameResultProperties.class)
public class GameConfig {
}
