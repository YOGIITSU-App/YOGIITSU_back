package com.YOGIITSU.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 키(아이디, 이메일, IP 등)별 시도 횟수를 슬라이딩 윈도우로 제한하는 메모리 기반 리미터.
 * 단일 인스턴스 기준이며, 서버 재시작 시 기록은 초기화된다.
 */
@Component
public class AttemptLimiter {

	/** 기록 보관 최대 기간 (가장 긴 제한 윈도우 이상: 비캐시 IP 일일 제한) */
	private static final Duration RETENTION = Duration.ofDays(1);

	private final Map<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();
	private final Clock clock;

	/** 기본 생성자 — 테스트에서 직접 생성할 때 사용 */
	public AttemptLimiter() {
		this(Clock.systemUTC());
	}

	@Autowired
	public AttemptLimiter(Clock clock) {
		this.clock = clock;
	}

	/**
	 * window 기간 내 기록이 limit회 이상이면 true
	 */
	public boolean isLimited(String key, int limit, Duration window) {
		Deque<Instant> deque = attempts.get(key);
		if (deque == null) {
			return false;
		}
		Instant threshold = clock.instant().minus(window);
		synchronized (deque) {
			long count = deque.stream().filter(t -> t.isAfter(threshold)).count();
			return count >= limit;
		}
	}

	public void record(String key) {
		Deque<Instant> deque = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
		synchronized (deque) {
			deque.addLast(clock.instant());
		}
	}

	public void reset(String key) {
		attempts.remove(key);
	}

	/**
	 * 모든 제한 규칙을 통과하면 1건을 기록하고 true를 반환한다.
	 * 하나라도 초과하면 기록하지 않고 false를 반환한다.
	 * isLimited + record의 원자적 버전으로, 동시 요청에서 제한 횟수를 초과하지 않는다.
	 *
	 * @param key   제한 대상 키 (다른 용도와 겹치지 않도록 접두사를 포함해야 한다)
	 * @param rules 검사할 제한 규칙 목록
	 * @return 모든 규칙을 통과하면 true, 하나라도 초과하면 false
	 */
	public boolean tryConsume(String key, LimitRule... rules) {
		boolean[] result = {false};
		attempts.compute(key, (k, deque) -> {
			if (deque == null) deque = new ArrayDeque<>();
			Instant now = clock.instant();
			synchronized (deque) {
				for (LimitRule rule : rules) {
					Instant threshold = now.minus(rule.window());
					long count = deque.stream().filter(t -> t.isAfter(threshold)).count();
					if (count >= rule.limit()) return deque;
				}
				deque.addLast(now);
				result[0] = true;
			}
			return deque;
		});
		return result[0];
	}

	/** tryConsume에서 사용할 제한 규칙 */
	public record LimitRule(int limit, Duration window) {}

	/**
	 * 보관 기간이 지난 기록 정리 (메모리 누수 방지)
	 */
	@Scheduled(fixedDelay = 600000) // 10분마다
	public void cleanup() {
		Instant threshold = clock.instant().minus(RETENTION);
		attempts.forEach((key, deque) -> attempts.computeIfPresent(key, (k, d) -> {
			synchronized (d) {
				while (!d.isEmpty() && !d.peekFirst().isAfter(threshold)) d.pollFirst();
				return d.isEmpty() ? null : d;
			}
		}));
	}
}
