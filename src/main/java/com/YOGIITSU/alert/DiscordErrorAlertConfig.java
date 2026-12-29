package com.YOGIITSU.alert;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.Arrays;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/**
 * 서버 ERROR 로그 Discord 알림 설정
 * dev/prod 프로필에서만 동작한다. (로컬 실행, 테스트에서는 비활성)
 * 웹훅 주소는 환경변수 DISCORD_WEBHOOK_URL 또는 배포 시 JAR에 포함되는 alert.properties에서 읽는다.
 */
@Slf4j
@Configuration
@Profile({"dev", "prod"})
public class DiscordErrorAlertConfig {

	private static final String APPENDER_NAME = "DISCORD_ERROR_ALERT";

	private final String webhookUrl;
	private final Environment environment;
	private DiscordErrorAlertAppender appender;

	public DiscordErrorAlertConfig(@Value("${alert.discord.webhook-url:}") String webhookUrl,
		Environment environment) {
		this.webhookUrl = webhookUrl == null ? "" : webhookUrl.trim();
		this.environment = environment;
	}

	@PostConstruct
	void register() {
		if (webhookUrl.isEmpty()) {
			log.info("Discord 오류 알림 비활성: 웹훅 주소가 설정되지 않았습니다.");
			return;
		}
		if (!webhookUrl.startsWith("https://")) {
			log.warn("Discord 오류 알림 비활성: 웹훅 주소 형식이 올바르지 않습니다.");
			return;
		}
		ILoggerFactory factory = LoggerFactory.getILoggerFactory();
		if (!(factory instanceof LoggerContext context)) {
			log.warn("Discord 오류 알림 비활성: Logback을 사용하지 않는 환경입니다.");
			return;
		}

		String env = Arrays.asList(environment.getActiveProfiles()).contains("prod") ? "prod" : "dev";
		appender = new DiscordErrorAlertAppender(new ErrorAlertPolicy(env, Clock.systemUTC()), webhookUrl);
		appender.setName(APPENDER_NAME);
		appender.setContext(context);
		appender.start();
		context.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(appender);
		log.info("Discord 오류 알림 활성: env={}", env);
	}

	@PreDestroy
	void unregister() {
		if (appender == null) {
			return;
		}
		ILoggerFactory factory = LoggerFactory.getILoggerFactory();
		if (factory instanceof LoggerContext context) {
			context.getLogger(Logger.ROOT_LOGGER_NAME).detachAppender(appender);
		}
		appender.stop();
	}
}
