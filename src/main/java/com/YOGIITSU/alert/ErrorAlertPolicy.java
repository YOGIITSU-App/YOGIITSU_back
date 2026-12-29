package com.YOGIITSU.alert;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 오류 알림 정책: 어떤 오류를 언제 보낼지 결정하고 Discord 메시지를 만든다.
 * - 같은 오류는 일정 시간 동안 한 번만 보내고, 그동안 묶인 횟수를 다음 알림에 표시한다.
 * - 전체 알림 수에 상한을 두어 장애 시 채널이 도배되지 않게 한다.
 * - 토큰, 이메일 등 민감한 값은 가린다.
 * 전송 자체는 하지 않는다. (스레드 안전)
 */
public class ErrorAlertPolicy {

	static final Duration DEDUPE_WINDOW = Duration.ofMinutes(10);
	static final Duration RATE_WINDOW = Duration.ofMinutes(10);
	static final int MAX_ALERTS_PER_WINDOW = 10;
	static final int MAX_MESSAGE_LENGTH = 800;
	static final int MAX_STACK_FRAMES = 6;
	private static final int MAX_TRACKED_KEYS = 500;
	private static final int COLOR_RED = 15158332;

	private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)?");
	private static final Pattern EMAIL = Pattern.compile("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})");
	private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]{8,}");
	private static final Pattern SECRET_PAIR =
		Pattern.compile("(?i)(password|passwd|secret|token|authorization|api[-_]?key)([\"']?\\s*[:=]\\s*[\"']?)[^\\s\"',;&}]+");

	private final String environment;
	private final Clock clock;
	private final ObjectMapper objectMapper = new ObjectMapper();

	private final Map<String, Entry> entries = new HashMap<>();
	private final Deque<Instant> sentTimes = new ArrayDeque<>();
	private int droppedByRateLimit = 0;

	private static final class Entry {
		Instant lastSent;
		int suppressed;
	}

	/** 알림 한 건에 필요한 정보 */
	public record ErrorEvent(String loggerName, String message, String request,
							 String exceptionClass, String exceptionMessage, List<String> stackFrames) {
	}

	public ErrorAlertPolicy(String environment, Clock clock) {
		this.environment = environment;
		this.clock = clock;
	}

	/**
	 * 알림을 보내야 하면 Discord 웹훅 JSON 본문을 반환한다. 억제 대상이면 비어 있다.
	 */
	public synchronized Optional<String> evaluate(ErrorEvent event) {
		Instant now = clock.instant();
		String key = keyOf(event);

		Entry entry = entries.get(key);
		if (entry != null && entry.lastSent.plus(DEDUPE_WINDOW).isAfter(now)) {
			entry.suppressed++;
			return Optional.empty();
		}

		while (!sentTimes.isEmpty() && !sentTimes.peekFirst().plus(RATE_WINDOW).isAfter(now)) {
			sentTimes.pollFirst();
		}
		if (sentTimes.size() >= MAX_ALERTS_PER_WINDOW) {
			droppedByRateLimit++;
			return Optional.empty();
		}

		int repeated = entry == null ? 0 : entry.suppressed;
		int dropped = droppedByRateLimit;

		if (entries.size() >= MAX_TRACKED_KEYS) {
			entries.entrySet().removeIf(e -> !e.getValue().lastSent.plus(DEDUPE_WINDOW).isAfter(now));
			if (entries.size() >= MAX_TRACKED_KEYS) {
				entries.clear();
			}
		}
		Entry updated = new Entry();
		updated.lastSent = now;
		entries.put(key, updated);
		sentTimes.addLast(now);
		droppedByRateLimit = 0;

		return Optional.of(buildPayload(event, repeated, dropped));
	}

	// 숫자는 오류마다 달라지는 값(ID 등)인 경우가 많아 같은 오류로 묶기 위해 제외한다.
	private static String keyOf(ErrorEvent event) {
		String message = event.message() == null ? "" : event.message();
		String normalized = message.replaceAll("\\d+", "#");
		if (normalized.length() > 120) {
			normalized = normalized.substring(0, 120);
		}
		return event.loggerName() + "|" + event.exceptionClass() + "|" + normalized;
	}

	private String buildPayload(ErrorEvent event, int repeated, int dropped) {
		List<Map<String, Object>> fields = new ArrayList<>();
		if (event.request() != null && !event.request().isBlank()) {
			fields.add(field("요청", "`" + truncate(sanitize(event.request()), 200) + "`", false));
		}
		fields.add(field("위치", "`" + shortLogger(event.loggerName()) + "`", true));
		if (event.exceptionClass() != null) {
			StringBuilder ex = new StringBuilder(shortLogger(event.exceptionClass()));
			if (event.exceptionMessage() != null && !event.exceptionMessage().isBlank()) {
				ex.append(": ").append(truncate(sanitize(event.exceptionMessage()), 300));
			}
			fields.add(field("예외", ex.toString(), false));
		}
		if (event.stackFrames() != null && !event.stackFrames().isEmpty()) {
			String frames = String.join("\n", event.stackFrames().stream().limit(MAX_STACK_FRAMES).toList());
			fields.add(field("스택", "```\n" + truncate(frames, 900) + "\n```", false));
		}
		if (repeated > 0) {
			fields.add(field("반복", "직전 알림 이후 같은 오류 " + repeated + "회 더 발생", false));
		}
		if (dropped > 0) {
			fields.add(field("생략", "알림 상한으로 다른 오류 알림 " + dropped + "건 생략됨", false));
		}

		Map<String, Object> embed = new LinkedHashMap<>();
		embed.put("title", "🚨 [" + environment + "] 서버 오류");
		embed.put("description", truncate(sanitize(event.message() == null ? "(메시지 없음)" : event.message()),
			MAX_MESSAGE_LENGTH));
		embed.put("color", COLOR_RED);
		embed.put("fields", fields);
		embed.put("timestamp", clock.instant().toString());

		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("embeds", List.of(embed));
		payload.put("allowed_mentions", Map.of("parse", List.of()));
		try {
			return objectMapper.writeValueAsString(payload);
		} catch (JsonProcessingException e) {
			return "{\"content\":\"[" + environment + "] 서버 오류 알림 생성 실패\"}";
		}
	}

	private static Map<String, Object> field(String name, String value, boolean inline) {
		Map<String, Object> field = new LinkedHashMap<>();
		field.put("name", name);
		field.put("value", value.isBlank() ? "-" : value);
		field.put("inline", inline);
		return field;
	}

	static String sanitize(String text) {
		if (text == null) {
			return "";
		}
		String result = JWT.matcher(text).replaceAll("<token>");
		result = BEARER.matcher(result).replaceAll("$1<token>");
		result = SECRET_PAIR.matcher(result).replaceAll("$1$2<hidden>");
		result = EMAIL.matcher(result).replaceAll("$1***@$2");
		return result;
	}

	private static String truncate(String text, int max) {
		return text.length() <= max ? text : text.substring(0, max) + "…";
	}

	private static String shortLogger(String name) {
		if (name == null) {
			return "-";
		}
		int index = name.lastIndexOf('.');
		return index < 0 ? name : name.substring(index + 1);
	}
}
