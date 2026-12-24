package io.github.leejeongwoo1.badminton.support;

import java.util.List;
import java.util.Map;

import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 모든 스프링 테스트가 개발 DB(localhost:5432) 대신 테스트 전용 PostgreSQL 컨테이너를 쓰게 한다.
 *
 * <p>{@code META-INF/spring.factories}에 등록돼 있어서 테스트 클래스에 따로 붙일 것이 없다.
 * 컨테이너는 테스트 실행(JVM) 한 번에 하나만 띄우고 모든 테스트가 같이 쓴다.
 * 실행이 끝나면 Testcontainers(Ryuk)가 지운다. 그래서 실행할 때마다 빈 DB에서 Flyway 마이그레이션부터 시작한다.
 */
public class TestDatabase implements ContextCustomizerFactory {

	private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
			.withEnv("TZ", "Asia/Seoul"); // compose.yaml(개발 DB)과 같게

	@Override
	public ContextCustomizer createContextCustomizer(Class<?> testClass,
			List<ContextConfigurationAttributes> configAttributes) {
		return new Customizer();
	}

	/** 모든 테스트에서 같은 값이어야 스프링이 만든 컨텍스트를 재사용한다 (equals/hashCode). */
	private static final class Customizer implements ContextCustomizer {

		@Override
		public void customizeContext(ConfigurableApplicationContext context, MergedContextConfiguration config) {
			synchronized (POSTGRES) {
				if (!POSTGRES.isRunning()) {
					POSTGRES.start();
				}
			}
			// 가장 앞에 넣어 application.properties의 개발 DB 주소를 덮어쓴다
			context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("testDatabase", Map.of(
					"spring.datasource.url", POSTGRES.getJdbcUrl(),
					"spring.datasource.username", POSTGRES.getUsername(),
					"spring.datasource.password", POSTGRES.getPassword())));
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof Customizer;
		}

		@Override
		public int hashCode() {
			return Customizer.class.hashCode();
		}
	}
}
