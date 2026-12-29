package com.YOGIITSU.alert;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import ch.qos.logback.core.AppenderBase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * ERROR 로그를 Discord 웹훅으로 보내는 Logback appender.
 * 로그를 남기는 스레드를 막지 않도록 전송은 별도 스레드에서 하고, 전송 실패는 무시한다.
 */
public class DiscordErrorAlertAppender extends AppenderBase<ILoggingEvent> {

	public static final String MDC_REQUEST = "request";
	private static final String APP_PACKAGE = "com.YOGIITSU";
	private static final String OWN_PACKAGE = "com.YOGIITSU.alert";

	private final ErrorAlertPolicy policy;
	private final Consumer<String> sender;
	private final ExecutorService executor;

	public DiscordErrorAlertAppender(ErrorAlertPolicy policy, String webhookUrl) {
		this(policy, httpSender(webhookUrl), new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
			new ArrayBlockingQueue<>(50), runnable -> {
			Thread thread = new Thread(runnable, "discord-error-alert");
			thread.setDaemon(true);
			return thread;
		}, new ThreadPoolExecutor.DiscardPolicy()));
	}

	DiscordErrorAlertAppender(ErrorAlertPolicy policy, Consumer<String> sender, ExecutorService executor) {
		this.policy = policy;
		this.sender = sender;
		this.executor = executor;
	}

	@Override
	protected void append(ILoggingEvent event) {
		try {
			if (!event.getLevel().isGreaterOrEqual(Level.ERROR)) {
				return;
			}
			String loggerName = event.getLoggerName();
			if (loggerName != null && loggerName.startsWith(OWN_PACKAGE)) {
				return; // 알림 전송 중 발생한 로그로 다시 알림이 만들어지는 것을 방지
			}

			IThrowableProxy throwable = event.getThrowableProxy();
			ErrorAlertPolicy.ErrorEvent errorEvent = new ErrorAlertPolicy.ErrorEvent(
				loggerName,
				event.getFormattedMessage(),
				event.getMDCPropertyMap() == null ? null : event.getMDCPropertyMap().get(MDC_REQUEST),
				throwable == null ? null : throwable.getClassName(),
				throwable == null ? null : throwable.getMessage(),
				stackFrames(throwable)
			);

			policy.evaluate(errorEvent).ifPresent(payload -> executor.execute(() -> {
				try {
					sender.accept(payload);
				} catch (Exception ignored) {
					// 알림 실패가 서비스에 영향을 주지 않도록 무시
				}
			}));
		} catch (Exception ignored) {
			// appender 내부 오류가 로그 호출부로 전파되지 않도록 무시
		}
	}

	// 애플리케이션 코드의 스택 위치를 우선 보여 준다. 없으면 최상단 몇 줄.
	private static List<String> stackFrames(IThrowableProxy throwable) {
		List<String> frames = new ArrayList<>();
		if (throwable == null) {
			return frames;
		}
		IThrowableProxy root = throwable;
		while (root.getCause() != null && root.getCause() != root) {
			root = root.getCause();
		}
		if (root != throwable) {
			frames.add("원인: " + root.getClassName() + (root.getMessage() == null ? "" : ": "
				+ ErrorAlertPolicy.sanitize(root.getMessage())));
		}
		StackTraceElementProxy[] elements = throwable.getStackTraceElementProxyArray();
		if (elements == null) {
			return frames;
		}
		for (StackTraceElementProxy element : elements) {
			String line = element.getStackTraceElement().toString();
			if (line.startsWith(APP_PACKAGE) && !line.contains("$$")) {
				frames.add(line);
			}
			if (frames.size() >= ErrorAlertPolicy.MAX_STACK_FRAMES) {
				return frames;
			}
		}
		if (frames.isEmpty() || (frames.size() == 1 && root != throwable)) {
			for (int i = 0; i < Math.min(3, elements.length); i++) {
				frames.add(elements[i].getStackTraceElement().toString());
			}
		}
		return frames;
	}

	private static Consumer<String> httpSender(String webhookUrl) {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
		URI uri = URI.create(webhookUrl);
		return payload -> {
			try {
				HttpRequest request = HttpRequest.newBuilder(uri)
					.timeout(Duration.ofSeconds(5))
					.header("Content-Type", "application/json; charset=utf-8")
					.POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
					.build();
				client.send(request, HttpResponse.BodyHandlers.discarding());
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} catch (Exception ignored) {
				// 전송 실패는 무시
			}
		};
	}

	@Override
	public void stop() {
		super.stop();
		executor.shutdown();
	}
}
