package com.YOGIITSU.repository;

import com.YOGIITSU.entity.ApiQuota;
import com.YOGIITSU.scheduler.CafeteriaScheduler;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ApiQuotaRepository 동시성 테스트
 * 50개 스레드가 동시에 tryConsumeCached/tryConsumeUncached를 호출해도
 * used·uncached_used가 각 limit을 초과하지 않음을 검증한다.
 */
@SpringBootTest
@TestPropertySource(properties = {
	"spring.datasource.url=jdbc:h2:mem:quota_conc;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"spring.datasource.driver-class-name=org.h2.Driver",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
	"spring.security.oauth2.client.registration.google.client-id=test-google-client",
	"spring.mail.host=localhost",
	"spring.mail.port=2525",
	"spring.mail.username=test@gmail.com",
	"spring.mail.password=test",
	"MAIL_HOST=localhost",
	"MAIL_PORT=2525",
	"MAIL_USERNAME=test@gmail.com",
	"GMAIL_APP_PASSWORD=test",
	"jwt.secret=ZTJlLXRlc3Qtc2VjcmV0LWtleS1mb3ItaHMyNTYtc2lnbmluZy0zMmJ5dGVzLW1pbmltdW0=",
	"jwt.access-token-expiry=3600000",
	"jwt.refresh-token-expiry=86400000",
	"SWAGGER_SERVER_URL=http://localhost",
	"cors.allowed-origin=http://localhost",
	"apple.client-id=test",
	"apple.team-id=test",
	"apple.key-id=test",
	"apple.private-key-content=test",
	"firebase.service-account-path=",
	"TMAP_APP_KEY=test-key"
})
class ApiQuotaConcurrencyTest {

	private static final int CACHED_LIMIT   = 10;
	private static final int UNCACHED_LIMIT = 5;
	private static final int THREADS        = 50;
	private static final LocalDate TODAY    = LocalDate.of(2026, 1, 15);

	@Autowired
	ApiQuotaRepository apiQuotaRepository;

	@MockitoBean
	CafeteriaScheduler cafeteriaScheduler;

	@BeforeEach
	void setUp() {
		apiQuotaRepository.deleteAll();
		apiQuotaRepository.save(ApiQuota.builder()
			.quotaDate(TODAY)
			.used(0).uncachedUsed(0)
			.limitCount(CACHED_LIMIT).uncachedLimit(UNCACHED_LIMIT)
			.build());
	}

	/** 카운트가 limit 이하인지 검증한다 (범용 헬퍼) */
	private int runConcurrent(java.util.concurrent.Callable<Integer> task) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(THREADS);
		List<Future<Integer>> futures = new ArrayList<>(THREADS);
		for (int i = 0; i < THREADS; i++) futures.add(pool.submit(task));
		pool.shutdown();
		pool.awaitTermination(10, TimeUnit.SECONDS);
		int total = 0;
		for (Future<Integer> f : futures) total += f.get();
		return total;
	}

	@DisplayName("한도차감_성공횟수limit이하_동시50스레드")
	@Test
	void 한도차감_성공횟수limit이하_동시50스레드() throws Exception {
		int successCount = runConcurrent(() -> apiQuotaRepository.tryConsumeCached(TODAY));

		assertThat(successCount).isLessThanOrEqualTo(CACHED_LIMIT);
		ApiQuota quota = apiQuotaRepository.findById(TODAY).orElseThrow();
		assertThat(quota.getUsed()).isEqualTo(successCount);
		assertThat(quota.getUsed()).isLessThanOrEqualTo(CACHED_LIMIT);
	}

	@DisplayName("한도차감_성공횟수정확히limit_동시50스레드")
	@Test
	void 한도차감_성공횟수정확히limit_동시50스레드() throws Exception {
		int successCount = runConcurrent(() -> apiQuotaRepository.tryConsumeCached(TODAY));

		// 50개 중 정확히 CACHED_LIMIT개만 성공
		assertThat(successCount).isEqualTo(CACHED_LIMIT);
		ApiQuota quota = apiQuotaRepository.findById(TODAY).orElseThrow();
		assertThat(quota.getUsed()).isEqualTo(CACHED_LIMIT);
	}

	@DisplayName("비캐시한도차감_성공횟수정확히uncachedLimit_동시50스레드")
	@Test
	void 비캐시한도차감_성공횟수정확히uncachedLimit_동시50스레드() throws Exception {
		// limit=100(여유 있음), uncached_limit=5 → uncached_used가 5에서 멈춰야 함
		apiQuotaRepository.deleteAll();
		apiQuotaRepository.save(ApiQuota.builder()
			.quotaDate(TODAY)
			.used(0).uncachedUsed(0)
			.limitCount(100).uncachedLimit(UNCACHED_LIMIT)
			.build());

		int successCount = runConcurrent(() -> apiQuotaRepository.tryConsumeUncached(TODAY));

		assertThat(successCount).isEqualTo(UNCACHED_LIMIT);
		ApiQuota quota = apiQuotaRepository.findById(TODAY).orElseThrow();
		assertThat(quota.getUncachedUsed()).isEqualTo(UNCACHED_LIMIT);
		// tryConsumeUncached는 used와 uncached_used를 같이 차감
		assertThat(quota.getUsed()).isEqualTo(UNCACHED_LIMIT);
	}
}
