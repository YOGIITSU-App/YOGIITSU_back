package com.YOGIITSU.alert;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.*;

class DiscordErrorAlertConfigTest {

	private static final String APPENDER = "DISCORD_ERROR_ALERT";

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(DiscordErrorAlertConfig.class);

	private static Logger rootLogger() {
		return ((LoggerContext) LoggerFactory.getILoggerFactory()).getLogger(Logger.ROOT_LOGGER_NAME);
	}

	@Test
	@DisplayName("프로필이_없으면_알림_설정이_등록되지_않음")
	void notRegisteredWithoutProfile() {
		runner.withPropertyValues("alert.discord.webhook-url=https://example.invalid/hook")
			.run(context -> {
				assertFalse(context.containsBean("discordErrorAlertConfig"));
				assertNull(rootLogger().getAppender(APPENDER));
			});
	}

	@Test
	@DisplayName("dev_프로필이어도_웹훅_주소가_없으면_appender_미등록")
	void notRegisteredWithoutWebhook() {
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
			.run(context -> {
				assertTrue(context.containsBean("discordErrorAlertConfig"));
				assertNull(rootLogger().getAppender(APPENDER));
			});
	}

	@Test
	@DisplayName("prod_프로필과_웹훅_주소가_있으면_appender_등록_후_종료시_해제")
	void registeredAndDetachedOnClose() {
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
			.withPropertyValues("alert.discord.webhook-url=https://example.invalid/hook")
			.run(context -> assertNotNull(rootLogger().getAppender(APPENDER)));

		assertNull(rootLogger().getAppender(APPENDER));
	}

	@Test
	@DisplayName("https가_아닌_웹훅_주소는_사용하지_않음")
	void rejectsNonHttpsWebhook() {
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
			.withPropertyValues("alert.discord.webhook-url=not-a-url")
			.run(context -> assertNull(rootLogger().getAppender(APPENDER)));
	}
}
