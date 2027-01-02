package com.YOGIITSU.support;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 테스트 중 특정 클래스가 남긴 로그를 모은다.
 * ERROR 로그는 Discord 오류 알림으로 전달되므로, 장애와 사용자 입력 문제의 로그 수준을 검증할 때 쓴다.
 */
public final class LogCapture implements AutoCloseable {

	private final Logger logger;
	private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

	private LogCapture(Class<?> target) {
		this.logger = (Logger) LoggerFactory.getLogger(target);
		appender.start();
		logger.addAppender(appender);
	}

	public static LogCapture of(Class<?> target) {
		return new LogCapture(target);
	}

	public List<ILoggingEvent> events(Level level) {
		return appender.list.stream().filter(e -> e.getLevel() == level).toList();
	}

	public boolean hasError() {
		return !events(Level.ERROR).isEmpty();
	}

	public boolean hasWarn() {
		return !events(Level.WARN).isEmpty();
	}

	@Override
	public void close() {
		logger.detachAppender(appender);
	}
}
