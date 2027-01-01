package com.YOGIITSU.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttemptLimiterTest {

	/** 시간을 직접 진행시킬 수 있는 테스트용 Clock */
	static class MutableClock extends Clock {
		private Instant now = Instant.parse("2026-01-01T00:00:00Z");

		void advance(Duration d) {
			now = now.plus(d);
		}

		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}

	@Test
	@DisplayName("윈도우_내_제한횟수_도달시_제한")
	void limitedWithinWindow() {
		MutableClock clock = new MutableClock();
		AttemptLimiter limiter = new AttemptLimiter(clock);

		for (int i = 0; i < 4; i++) {
			limiter.record("k");
		}
		assertFalse(limiter.isLimited("k", 5, Duration.ofMinutes(15)));

		limiter.record("k");
		assertTrue(limiter.isLimited("k", 5, Duration.ofMinutes(15)));
	}

	@Test
	@DisplayName("윈도우가_지나면_제한_해제")
	void releasedAfterWindow() {
		MutableClock clock = new MutableClock();
		AttemptLimiter limiter = new AttemptLimiter(clock);
		limiter.record("k");
		assertTrue(limiter.isLimited("k", 1, Duration.ofMinutes(1)));

		clock.advance(Duration.ofSeconds(61));
		assertFalse(limiter.isLimited("k", 1, Duration.ofMinutes(1)));
	}

	@Test
	@DisplayName("reset_후_제한_해제")
	void reset() {
		AttemptLimiter limiter = new AttemptLimiter(new MutableClock());
		limiter.record("k");
		limiter.reset("k");
		assertFalse(limiter.isLimited("k", 1, Duration.ofMinutes(1)));
	}

	@Test
	@DisplayName("tryConsume_모든규칙_통과시_true반환_1건기록")
	void tryConsume_성공시_1건만_기록() {
		MutableClock clock = new MutableClock();
		AttemptLimiter limiter = new AttemptLimiter(clock);

		boolean result = limiter.tryConsume("k",
			new AttemptLimiter.LimitRule(2, Duration.ofMinutes(1)));

		assertTrue(result);
		// 1건 기록됨: 1 이상 제한에 걸리고, 2 이상 제한에는 안 걸림
		assertTrue(limiter.isLimited("k", 1, Duration.ofMinutes(1)));
		assertFalse(limiter.isLimited("k", 2, Duration.ofMinutes(1)));
	}

	@Test
	@DisplayName("tryConsume_제한_초과시_false반환_기록없음")
	void tryConsume_거부시_기록없음() {
		MutableClock clock = new MutableClock();
		AttemptLimiter limiter = new AttemptLimiter(clock);

		limiter.record("k"); // 1건 기록 → limit 도달
		boolean result = limiter.tryConsume("k",
			new AttemptLimiter.LimitRule(1, Duration.ofMinutes(1)));

		assertFalse(result);
		// 여전히 1건만 기록 (2건이 됐다면 isLimited(2)가 true)
		assertFalse(limiter.isLimited("k", 2, Duration.ofMinutes(1)));
	}

	@Test
	@DisplayName("tryConsume_여러규칙_하나라도_초과시_기록없음")
	void tryConsume_여러규칙_중_하나_초과() {
		MutableClock clock = new MutableClock();
		AttemptLimiter limiter = new AttemptLimiter(clock);

		// 분당 제한(5) 내 4건 기록
		for (int i = 0; i < 4; i++) limiter.record("k");

		// 분당(5) 통과, 일일(3) 초과 → false
		boolean result = limiter.tryConsume("k",
			new AttemptLimiter.LimitRule(5, Duration.ofMinutes(1)),
			new AttemptLimiter.LimitRule(3, Duration.ofDays(1)));

		assertFalse(result);
		// 기록 없음 — 여전히 4건
		assertFalse(limiter.isLimited("k", 5, Duration.ofDays(1)));
	}

	@Test
	@DisplayName("tryConsume_동시요청_정확히_limit건만_통과")
	void tryConsume_동시요청_정확히_limit건만_통과() throws Exception {
		MutableClock clock = new MutableClock();
		AttemptLimiter limiter = new AttemptLimiter(clock);
		int limit = 3;
		int threads = 10;

		CountDownLatch ready = new CountDownLatch(threads);
		CountDownLatch start = new CountDownLatch(1);
		AtomicInteger success = new AtomicInteger(0);
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		List<Future<?>> futures = new ArrayList<>();

		for (int i = 0; i < threads; i++) {
			futures.add(pool.submit(() -> {
				ready.countDown();
				try { start.await(); } catch (InterruptedException ignored) {}
				if (limiter.tryConsume("k", new AttemptLimiter.LimitRule(limit, Duration.ofMinutes(1)))) {
					success.incrementAndGet();
				}
			}));
		}

		ready.await();
		start.countDown();
		pool.shutdown();
		pool.awaitTermination(5, TimeUnit.SECONDS);
		for (Future<?> f : futures) f.get(5, TimeUnit.SECONDS);

		assertEquals(limit, success.get());
	}

	@Test
	@DisplayName("tryConsume_cleanup_동시실행_경쟁조건_없음")
	void tryConsume_cleanup_동시실행_경쟁조건_없음() throws Exception {
		// 반복마다 새 키를 사용해 cleanup이 만료 기록을 실제로 삭제하는 경로와 tryConsume이 겹치도록 유도
		for (int iter = 0; iter < 50; iter++) {
			MutableClock clock = new MutableClock();
			AttemptLimiter limiter = new AttemptLimiter(clock);
			String key = "k-" + iter;
			int limit = 1;

			// 스레드 시작 전: 같은 키로 1건 기록 후 25시간 이동
			// → cleanup이 만료된 기록(보관 기간 1일 초과)을 실제로 삭제하는 경로를 실행
			limiter.record(key);
			clock.advance(Duration.ofHours(25));

			CountDownLatch ready = new CountDownLatch(3);
			CountDownLatch start = new CountDownLatch(1);
			AtomicInteger success = new AtomicInteger(0);
			ExecutorService pool = Executors.newFixedThreadPool(3);
			List<Future<?>> futures = new ArrayList<>();

			// 2개 스레드가 동시에 tryConsume 시도
			for (int t = 0; t < 2; t++) {
				futures.add(pool.submit(() -> {
					ready.countDown();
					try { start.await(); } catch (InterruptedException ignored) {}
					if (limiter.tryConsume(key, new AttemptLimiter.LimitRule(limit, Duration.ofMinutes(1)))) {
						success.incrementAndGet();
					}
				}));
			}
			// 1개 스레드가 동시에 cleanup 실행 (만료된 기록 삭제)
			futures.add(pool.submit(() -> {
				ready.countDown();
				try { start.await(); } catch (InterruptedException ignored) {}
				limiter.cleanup();
			}));

			ready.await();
			start.countDown();
			pool.shutdown();
			pool.awaitTermination(5, TimeUnit.SECONDS);
			for (Future<?> f : futures) f.get(5, TimeUnit.SECONDS);

			// limit=1 이므로 성공은 정확히 1건 (경쟁 조건 없으면 2건 성공 불가)
			assertEquals(limit, success.get(), "iter=" + iter + "에서 성공 건수가 limit을 초과");
			assertTrue(limiter.isLimited(key, 1, Duration.ofMinutes(1)),
				"iter=" + iter + "에서 성공 기록이 남아 있지 않음");
		}
	}

	@Test
	@DisplayName("보관기간_지난_기록_정리")
	void cleanup() {
		MutableClock clock = new MutableClock();
		AttemptLimiter limiter = new AttemptLimiter(clock);
		limiter.record("k");

		// 보관 기간(1일) 이내에는 유지
		clock.advance(Duration.ofHours(2));
		limiter.cleanup();
		assertTrue(limiter.isLimited("k", 1, Duration.ofDays(1)));

		// 보관 기간이 지나면 정리
		clock.advance(Duration.ofHours(23));
		limiter.cleanup();
		assertFalse(limiter.isLimited("k", 1, Duration.ofDays(2)));
	}
}
