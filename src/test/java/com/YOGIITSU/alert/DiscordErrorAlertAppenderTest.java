package com.YOGIITSU.alert;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class DiscordErrorAlertAppenderTest {

	/** 호출한 스레드에서 바로 실행하는 테스트용 실행기 */
	static class DirectExecutor extends AbstractExecutorService {
		private boolean shutdown;

		@Override
		public void execute(Runnable command) {
			command.run();
		}

		@Override
		public void shutdown() {
			shutdown = true;
		}

		@Override
		public List<Runnable> shutdownNow() {
			shutdown = true;
			return List.of();
		}

		@Override
		public boolean isShutdown() {
			return shutdown;
		}

		@Override
		public boolean isTerminated() {
			return shutdown;
		}

		@Override
		public boolean awaitTermination(long timeout, TimeUnit unit) {
			return true;
		}
	}

	private final List<String> sent = new ArrayList<>();
	private LoggerContext context;
	private Logger logger;
	private DiscordErrorAlertAppender appender;

	@BeforeEach
	void setUp() {
		context = (LoggerContext) LoggerFactory.getILoggerFactory();
		logger = context.getLogger("com.YOGIITSU.test.AlertProbe");
		appender = new DiscordErrorAlertAppender(new ErrorAlertPolicy("dev", Clock.systemUTC()), sent::add,
			new DirectExecutor());
		appender.setContext(context);
		appender.start();
	}

	@AfterEach
	void tearDown() {
		appender.stop();
		MDC.clear();
	}

	private LoggingEvent event(String loggerName, Level level, String message, Throwable throwable) {
		return new LoggingEvent("fqcn", context.getLogger(loggerName), level, message, throwable, null);
	}

	@Test
	@DisplayName("ERROR_로그만_전송")
	void sendsOnlyErrorLevel() {
		appender.doAppend(event(logger.getName(), Level.WARN, "warn message", null));
		appender.doAppend(event(logger.getName(), Level.INFO, "info message", null));
		assertTrue(sent.isEmpty());

		appender.doAppend(event(logger.getName(), Level.ERROR, "error message", null));
		assertEquals(1, sent.size());
		assertTrue(sent.get(0).contains("[dev] 서버 오류"));
		assertTrue(sent.get(0).contains("error message"));
	}

	@Test
	@DisplayName("요청_정보와_예외_스택을_포함")
	void includesRequestAndStack() {
		MDC.put(DiscordErrorAlertAppender.MDC_REQUEST, "POST /inquiries");
		RuntimeException exception = new RuntimeException("outer", new IllegalStateException("root cause"));

		appender.doAppend(event(logger.getName(), Level.ERROR, "failed to save", exception));

		assertEquals(1, sent.size());
		String payload = sent.get(0);
		assertTrue(payload.contains("POST /inquiries"));
		assertTrue(payload.contains("RuntimeException: outer"));
		assertTrue(payload.contains("IllegalStateException: root cause"));
		assertTrue(payload.contains("DiscordErrorAlertAppenderTest"));
	}

	@Test
	@DisplayName("알림_패키지_자체의_로그는_전송하지_않음")
	void ignoresOwnPackageLogs() {
		appender.doAppend(event("com.YOGIITSU.alert.DiscordErrorAlertConfig", Level.ERROR, "self error", null));

		assertTrue(sent.isEmpty());
	}

	@Test
	@DisplayName("전송_실패가_로그_호출부로_전파되지_않음")
	void senderFailureIsSwallowed() {
		DiscordErrorAlertAppender failing = new DiscordErrorAlertAppender(
			new ErrorAlertPolicy("dev", Clock.systemUTC()),
			payload -> {
				throw new IllegalStateException("network down");
			}, new DirectExecutor());
		failing.setContext(context);
		failing.start();

		assertDoesNotThrow(() -> failing.doAppend(event(logger.getName(), Level.ERROR, "error", null)));
		failing.stop();
	}
}
