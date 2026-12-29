package com.YOGIITSU.alert;

import com.YOGIITSU.alert.ErrorAlertPolicy.ErrorEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ErrorAlertPolicyTest {

	static class MutableClock extends Clock {
		private Instant now = Instant.parse("2026-01-01T00:00:00Z");

		void advance(Duration d) {
			now = now.plus(d);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}

	private final MutableClock clock = new MutableClock();
	private final ErrorAlertPolicy policy = new ErrorAlertPolicy("prod", clock);
	private final ObjectMapper mapper = new ObjectMapper();

	private ErrorEvent event(String message) {
		return new ErrorEvent("com.YOGIITSU.config.handler.GlobalExceptionHandler", message, "GET /buildings/1",
			"java.lang.IllegalStateException", "boom",
			List.of("com.YOGIITSU.service.BuildingService.getBuildingDetail(BuildingService.java:40)"));
	}

	private JsonNode embed(String payload) throws Exception {
		return mapper.readTree(payload).get("embeds").get(0);
	}

	private String fieldValue(JsonNode embed, String name) {
		for (JsonNode field : embed.get("fields")) {
			if (name.equals(field.get("name").asText())) {
				return field.get("value").asText();
			}
		}
		return null;
	}

	@Test
	@DisplayName("오류_알림_본문_구성")
	void payloadContents() throws Exception {
		Optional<String> payload = policy.evaluate(event("Unexpected exception occurred: boom"));

		assertTrue(payload.isPresent());
		JsonNode embed = embed(payload.get());
		assertEquals("🚨 [prod] 서버 오류", embed.get("title").asText());
		assertEquals("Unexpected exception occurred: boom", embed.get("description").asText());
		assertEquals("`GET /buildings/1`", fieldValue(embed, "요청"));
		assertEquals("`GlobalExceptionHandler`", fieldValue(embed, "위치"));
		assertEquals("IllegalStateException: boom", fieldValue(embed, "예외"));
		assertTrue(fieldValue(embed, "스택").contains("BuildingService.getBuildingDetail"));
		assertNull(fieldValue(embed, "반복"));
		// 멘션이 발생하지 않도록 설정
		assertEquals(0, mapper.readTree(payload.get()).get("allowed_mentions").get("parse").size());
	}

	@Test
	@DisplayName("같은_오류는_10분간_한_번만_보내고_묶인_횟수를_다음_알림에_표시")
	void dedupeWithinWindow() throws Exception {
		assertTrue(policy.evaluate(event("DB error id=1")).isPresent());
		// 숫자만 다른 같은 오류는 묶인다
		assertTrue(policy.evaluate(event("DB error id=2")).isEmpty());
		assertTrue(policy.evaluate(event("DB error id=37")).isEmpty());

		clock.advance(Duration.ofMinutes(11));
		Optional<String> next = policy.evaluate(event("DB error id=4"));

		assertTrue(next.isPresent());
		assertEquals("직전 알림 이후 같은 오류 2회 더 발생", fieldValue(embed(next.get()), "반복"));
	}

	@Test
	@DisplayName("서로_다른_오류는_각각_전송")
	void differentErrorsSentSeparately() {
		assertTrue(policy.evaluate(event("first error")).isPresent());
		assertTrue(policy.evaluate(event("second error")).isPresent());
	}

	@Test
	@DisplayName("전체_알림_상한_초과분은_생략하고_이후_알림에_생략_건수_표시")
	void globalRateLimit() throws Exception {
		for (int i = 0; i < ErrorAlertPolicy.MAX_ALERTS_PER_WINDOW; i++) {
			assertTrue(policy.evaluate(event("error type " + (char) ('a' + i))).isPresent());
		}
		assertTrue(policy.evaluate(event("error type x")).isEmpty());
		assertTrue(policy.evaluate(event("error type y")).isEmpty());

		clock.advance(Duration.ofMinutes(11));
		Optional<String> next = policy.evaluate(event("error type z"));

		assertTrue(next.isPresent());
		assertEquals("알림 상한으로 다른 오류 알림 2건 생략됨", fieldValue(embed(next.get()), "생략"));
	}

	@Test
	@DisplayName("토큰_이메일_비밀값은_가려서_전송")
	void sanitizesSensitiveValues() throws Exception {
		String jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.abcDEF123_-xyz";
		Optional<String> payload = policy.evaluate(new ErrorEvent("com.YOGIITSU.service.EmailService",
			"메일 전송 실패: to=somebody@gmail.com token=" + jwt + " password=Secret123! Authorization: Bearer abcdefghijkl",
			"POST /email/send-code", null, null, List.of()));

		String text = payload.orElseThrow();
		assertFalse(text.contains("somebody@gmail.com"));
		assertFalse(text.contains(jwt));
		assertFalse(text.contains("Secret123!"));
		assertFalse(text.contains("abcdefghijkl"));
		assertTrue(embed(text).get("description").asText().contains("s***@gmail.com"));
	}

	@Test
	@DisplayName("긴_메시지는_잘라서_전송")
	void truncatesLongMessage() throws Exception {
		Optional<String> payload = policy.evaluate(event("x".repeat(5000)));

		assertTrue(embed(payload.orElseThrow()).get("description").asText().length()
			<= ErrorAlertPolicy.MAX_MESSAGE_LENGTH + 1);
	}
}
