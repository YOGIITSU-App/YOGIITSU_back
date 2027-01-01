package com.YOGIITSU.service;

import com.YOGIITSU.config.CacheConfig;
import com.YOGIITSU.dto.RequestDto.PedestrianRouteRequestDto;
import com.YOGIITSU.dto.ResponseDto.PedestrianRouteResponseDto;
import com.YOGIITSU.entity.ApiQuota;
import com.YOGIITSU.entity.Building;
import com.YOGIITSU.exception.auth.TooManyRequestsException;
import com.YOGIITSU.repository.ApiQuotaRepository;
import com.YOGIITSU.repository.BuildingRepository;
import com.YOGIITSU.repository.RouteCacheRepository;
import com.YOGIITSU.scheduler.CafeteriaScheduler;
import com.YOGIITSU.security.AttemptLimiter;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TmapRouteService 통합 테스트
 * - DB: H2 인메모리 (MySQL 모드)
 * - TMAP API: WireMock 스텁
 * - Clock: MutableClock (@Primary로 ClockConfig 빈 대체)
 * - 메트릭: 테스트 전·후 카운터 차이로 검증 (공유 MeterRegistry 누적 방지)
 */
@SpringBootTest
@TestPropertySource(properties = {
	"spring.datasource.url=jdbc:h2:mem:tmap_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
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
	"TMAP_APP_KEY=test-key",
	"tmap.app-key=test-key",
	"tmap.daily-limit=10",
	"tmap.uncached-limit=6",
	"tmap.uncached-ip-per-minute=2",
	"tmap.uncached-ip-per-day=4",
	"tmap.snap-threshold-meters=50.0",
	// 캠퍼스 범위: 위도 37.0~37.1, 경도 127.0~127.1
	"tmap.campus.lat-min=37.0",
	"tmap.campus.lat-max=37.1",
	"tmap.campus.lon-min=127.0",
	"tmap.campus.lon-max=127.1"
})
class TmapRouteServiceIntegrationTest {

	// ------------------------------------------------------------------ WireMock --

	static final WireMockServer wireMock;

	static {
		wireMock = new WireMockServer(WireMockConfiguration.options().dynamicPort());
		wireMock.start();
	}

	@DynamicPropertySource
	static void overrideTmapUrl(DynamicPropertyRegistry r) {
		r.add("tmap.base-url", wireMock::baseUrl);
	}

	@AfterAll
	static void stopWireMock() {
		wireMock.stop();
	}

	// ------------------------------------------------------------------ MutableClock --

	static class MutableClock extends Clock {
		private volatile Instant instant;
		private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

		MutableClock(Instant instant) { this.instant = instant; }

		void advance(Duration d) { this.instant = this.instant.plus(d); }
		void reset(Instant i)    { this.instant = i; }

		@Override public ZoneId getZone()          { return ZONE; }
		@Override public Clock withZone(ZoneId z)  { return this; }
		@Override public Instant instant()         { return instant; }
	}

	@TestConfiguration
	static class TestClockConfig {
		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock(Instant.parse("2026-01-15T01:00:00Z")); // Asia/Seoul 10:00 AM
		}
	}

	// ------------------------------------------------------------------ 주입 --

	@MockitoBean
	CafeteriaScheduler cafeteriaScheduler;

	@Autowired TmapRouteService     tmapRouteService;
	@Autowired BuildingRepository   buildingRepository;
	@Autowired ApiQuotaRepository   apiQuotaRepository;
	@Autowired RouteCacheRepository routeCacheRepository;
	@Autowired CacheManager         cacheManager;
	@Autowired MutableClock         clock;
	@Autowired MeterRegistry        meterRegistry;
	@Autowired AttemptLimiter       attemptLimiter;

	// IP 제한 테스트에 사용하는 모든 IP 목록 (BeforeEach에서 키 초기화)
	private static final List<String> TEST_IPS = List.of(
		"1.2.3.4", "5.6.7.8",
		"2.0.0.1", "2.0.0.2", "2.0.0.3", "2.0.0.4", "2.0.0.5", "2.0.0.6", "2.0.0.7"
	);

	// ------------------------------------------------------------------ 픽스처 --

	Building buildingA;
	Building buildingB;

	@BeforeEach
	void setUp() {
		routeCacheRepository.deleteAll();
		apiQuotaRepository.deleteAll();
		buildingRepository.deleteAll();
		clearL1Cache();
		clearFailureCache();
		wireMock.resetAll();
		clock.reset(Instant.parse("2026-01-15T01:00:00Z"));

		// IP 제한 키 초기화 (AttemptLimiter는 컨텍스트 내에서 공유됨)
		TEST_IPS.stream()
			.map(ip -> "route-uncached:" + ip)
			.forEach(attemptLimiter::reset);

		buildingA = buildingRepository.save(Building.builder()
			.name("A동").latitude(37.05).longitude(127.05).build());
		buildingB = buildingRepository.save(Building.builder()
			.name("B동").latitude(37.06).longitude(127.06).build());
	}

	// ------------------------------------------------------------------ 헬퍼 --

	private void clearL1Cache() {
		var cache = cacheManager.getCache(CacheConfig.ROUTE_CACHE);
		if (cache != null) cache.clear();
	}

	private void clearFailureCache() {
		var cache = cacheManager.getCache(CacheConfig.ROUTE_FAILURE_CACHE);
		if (cache != null) cache.clear();
	}

	/** 리플렉션으로 PedestrianRouteRequestDto 필드 설정 (DTO에 @Builder 없음) */
	private static PedestrianRouteRequestDto buildDto(
			Long startId, Long endId, Double lat, Double lon)
			throws ReflectiveOperationException {
		PedestrianRouteRequestDto dto = new PedestrianRouteRequestDto();
		setField(dto, "startBuildingId", startId);
		setField(dto, "endBuildingId",   endId);
		setField(dto, "startLatitude",   lat);
		setField(dto, "startLongitude",  lon);
		return dto;
	}

	/** 건물 → 현재 위치 요청용 (startBuildingId, 도착 좌표) */
	private static PedestrianRouteRequestDto buildDtoEndCoords(
			Long startId, Double endLat, Double endLon)
			throws ReflectiveOperationException {
		PedestrianRouteRequestDto dto = new PedestrianRouteRequestDto();
		setField(dto, "startBuildingId", startId);
		setField(dto, "endBuildingId",   null);
		setField(dto, "endLatitude",     endLat);
		setField(dto, "endLongitude",    endLon);
		return dto;
	}

	private static void setField(Object obj, String name, Object value)
			throws ReflectiveOperationException {
		Field f = obj.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(obj, value);
	}

	/** 카운터 현재값 조회 */
	private double cnt(String name) {
		return meterRegistry.counter(name).count();
	}

	/** TMAP 200 정상 응답 스텁 */
	private void stubTmapOk(int totalTime) {
		wireMock.stubFor(post(urlPathEqualTo("/tmap/routes/pedestrian"))
			.willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody("""
					{
					    "features": [
					        {
					            "type": "Feature",
					            "geometry": {"type": "Point", "coordinates": [127.05, 37.05]},
					            "properties": {
					                "index": 0, "pointType": "SP", "turnType": 200,
					                "name": "A동", "totalTime": %d, "totalDistance": 500
					            }
					        },
					        {
					            "type": "Feature",
					            "geometry": {"type": "Point", "coordinates": [127.06, 37.06]},
					            "properties": {
					                "index": 1, "pointType": "EP", "turnType": 201, "name": "B동"
					            }
					        }
					    ]
					}
					""".formatted(totalTime))));
	}

	/** TMAP 오류 스텁 (임의 HTTP 상태 코드) */
	private void stubTmapStatus(int status) {
		wireMock.stubFor(post(urlPathEqualTo("/tmap/routes/pedestrian"))
			.willReturn(aResponse().withStatus(status)));
	}

	/** features가 빈 배열인 TMAP 응답 스텁 */
	private void stubTmapEmptyFeatures() {
		wireMock.stubFor(post(urlPathEqualTo("/tmap/routes/pedestrian"))
			.willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody("{\"features\":[]}")));
	}

	/** 만료된 L2 캐시 행을 직접 삽입한다 */
	private void insertExpiredL2Cache(String json) {
		LocalDateTime now = LocalDateTime.now(clock);
		routeCacheRepository.upsert(
			buildingA.getId(), buildingB.getId(),
			json, now.minusDays(10), now.minusDays(1));
	}

	/** L1 캐시에 저장된 키를 직접 조회한다 */
	private Object getL1(String key) {
		CaffeineCache c = (CaffeineCache) cacheManager.getCache(CacheConfig.ROUTE_CACHE);
		return c == null ? null : c.getNativeCache().getIfPresent(key);
	}

	private static final String VALID_CACHED_JSON = """
		{
		    "features": [
		        {
		            "type": "Feature",
		            "geometry": {"type": "Point", "coordinates": [127.05, 37.05]},
		            "properties": {
		                "index": 0, "pointType": "SP", "turnType": 200,
		                "name": "A동", "totalTime": 999, "totalDistance": 1500
		            }
		        },
		        {
		            "type": "Feature",
		            "geometry": {"type": "Point", "coordinates": [127.06, 37.06]},
		            "properties": {"index": 1, "pointType": "EP", "turnType": 201, "name": "B동"}
		        }
		    ]
		}
		""";

	/** 비캐시 흐름 진입 좌표 (캠퍼스 내부, snap 임계 50m 초과) */
	private static final double UNCACHED_LAT = 37.055;
	private static final double UNCACHED_LON = 127.055;

	// ================================================================ 기존 시나리오 ================================================================

	@DisplayName("경로조회_성공_TMAP호출후L2캐시저장")
	@Test
	void 경로조회_성공_TMAP호출후L2캐시저장() throws Exception {
		stubTmapOk(300);

		double callBefore = cnt("tmap.call.count");
		double missBefore = cnt("tmap.cache.miss");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("TMAP");
		assertThat(result.getTravelTime()).isEqualTo(300);
		assertThat(routeCacheRepository.findAll()).hasSize(1);
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.call.count") - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss") - missBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_성공_L1캐시적중")
	@Test
	void 경로조회_성공_L1캐시적중() throws Exception {
		stubTmapOk(300);
		var req = buildDto(buildingA.getId(), buildingB.getId(), null, null);

		// 첫 호출 → TMAP
		tmapRouteService.getRoute(req, "1.2.3.4");

		double hitBefore = cnt("tmap.cache.hit");

		// 두 번째 호출 → L1 캐시 적중
		PedestrianRouteResponseDto second = tmapRouteService.getRoute(req, "1.2.3.4");
		assertThat(second.getSource()).isEqualTo("CACHE");
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.cache.hit") - hitBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_성공_L2캐시적중_L1초기화후")
	@Test
	void 경로조회_성공_L2캐시적중_L1초기화후() throws Exception {
		stubTmapOk(300);
		var req = buildDto(buildingA.getId(), buildingB.getId(), null, null);

		// 첫 호출로 L2 저장
		tmapRouteService.getRoute(req, "1.2.3.4");

		// L1 클리어
		clearL1Cache();

		double hitBefore  = cnt("tmap.cache.hit");
		double missBefore = cnt("tmap.cache.miss");

		// 재호출 → L2 적중 (TMAP 미호출)
		PedestrianRouteResponseDto result = tmapRouteService.getRoute(req, "1.2.3.4");
		assertThat(result.getSource()).isEqualTo("CACHE");
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.cache.hit")  - hitBefore).isEqualTo(1.0);
		// L2에서 반환됐으므로 cacheMiss는 증가하지 않음
		assertThat(cnt("tmap.cache.miss") - missBefore).isEqualTo(0.0);
	}

	@DisplayName("경로조회_성공_L2만료후TMAP재호출")
	@Test
	void 경로조회_성공_L2만료후TMAP재호출() throws Exception {
		stubTmapOk(300);

		// 만료된 L2 행 직접 삽입
		insertExpiredL2Cache(VALID_CACHED_JSON);

		double callBefore = cnt("tmap.call.count");
		double missBefore = cnt("tmap.cache.miss");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		// findValidCache 미스(만료) → TMAP 재호출
		assertThat(result.getSource()).isEqualTo("TMAP");
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.call.count") - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss") - missBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_FALLBACK_출발도착동일건물")
	@Test
	void 경로조회_FALLBACK_출발도착동일건물() throws Exception {
		double fallbackBefore = cnt("tmap.fallback.count");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingA.getId(), null, null), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(0, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_CACHE반환_TMAP장애stale있음")
	@Test
	void 경로조회_CACHE반환_TMAP장애stale있음() throws Exception {
		stubTmapStatus(500);
		insertExpiredL2Cache(VALID_CACHED_JSON);

		double callBefore  = cnt("tmap.call.count");
		double errorBefore = cnt("tmap.call.error");
		double missBefore  = cnt("tmap.cache.miss");
		double staleBefore = cnt("tmap.cache.stale");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		// stale 캐시에서 반환 — totalTime=999
		assertThat(result.getSource()).isEqualTo("CACHE");
		assertThat(result.getTravelTime()).isEqualTo(999);

		assertThat(cnt("tmap.call.count")   - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.error")   - errorBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss")   - missBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.stale")  - staleBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_FALLBACK_TMAP장애stale없음")
	@Test
	void 경로조회_FALLBACK_TMAP장애stale없음() throws Exception {
		stubTmapStatus(500);

		double callBefore     = cnt("tmap.call.count");
		double errorBefore    = cnt("tmap.call.error");
		double missBefore     = cnt("tmap.cache.miss");
		double fallbackBefore = cnt("tmap.fallback.count");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");

		assertThat(cnt("tmap.call.count")     - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.error")     - errorBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss")     - missBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_FALLBACK_일일한도소진")
	@Test
	void 경로조회_FALLBACK_일일한도소진() throws Exception {
		// used = limit_count → tryConsumeCached 항상 0 반환
		LocalDate today = LocalDate.now(clock);
		apiQuotaRepository.save(ApiQuota.builder()
			.quotaDate(today).used(10).uncachedUsed(0).limitCount(10).uncachedLimit(6).build());

		double callBefore     = cnt("tmap.call.count");
		double missBefore     = cnt("tmap.cache.miss");
		double fallbackBefore = cnt("tmap.fallback.count");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(0, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.call.count")     - callBefore).isEqualTo(0.0);  // TMAP 미호출
		assertThat(cnt("tmap.cache.miss")     - missBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_FALLBACK_캠퍼스외부현재위치")
	@Test
	void 경로조회_FALLBACK_캠퍼스외부현재위치() throws Exception {
		double outBefore      = cnt("tmap.out.of.campus");
		double fallbackBefore = cnt("tmap.fallback.count");

		// 캠퍼스 범위(37.0~37.1, 127.0~127.1) 밖
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), 0.0, 0.0), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(0, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.out.of.campus")  - outBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_성공_캠퍼스내부snap없음uncached흐름")
	@Test
	void 경로조회_성공_캠퍼스내부snap없음uncached흐름() throws Exception {
		stubTmapOk(200);

		double callBefore    = cnt("tmap.call.count");
		double snappedBefore = cnt("tmap.snapped.count");

		// 캠퍼스 내부이지만 A동(37.05, 127.05)에서 ~700m 떨어진 좌표 → snap 임계(50m) 초과
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("TMAP");
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.call.count")    - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.snapped.count") - snappedBefore).isEqualTo(0.0); // snap 미발생
	}

	@DisplayName("경로조회_성공_캠퍼스내부snap적중")
	@Test
	void 경로조회_성공_캠퍼스내부snap적중() throws Exception {
		stubTmapOk(300);

		double snappedBefore = cnt("tmap.snapped.count");
		double callBefore    = cnt("tmap.call.count");
		double missBefore    = cnt("tmap.cache.miss");

		// A동(37.05, 127.05)과 약 1m 거리 → snap 성공 (임계 50m 이내)
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), 37.05001, 127.05001), "1.2.3.4");

		assertThat(result.getSnapped()).isTrue();
		assertThat(result.getSnappedBuilding()).isNotNull();
		assertThat(result.getSource()).isEqualTo("TMAP");
		assertThat(result.getTravelTime()).isEqualTo(300);

		assertThat(cnt("tmap.snapped.count") - snappedBefore).isEqualTo(1.0);
		// snap 후 handleBuildingPair로 진입 → L1/L2 미스이므로 TMAP 1회 호출
		assertThat(cnt("tmap.call.count")    - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss")    - missBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_FALLBACK_features없음L1L2저장안됨")
	@Test
	void 경로조회_FALLBACK_features없음L1L2저장안됨() throws Exception {
		stubTmapEmptyFeatures();

		double callBefore     = cnt("tmap.call.count");
		double errorBefore    = cnt("tmap.call.error");
		double missBefore     = cnt("tmap.cache.miss");
		double fallbackBefore = cnt("tmap.fallback.count");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");

		// L2에 저장되지 않았음
		assertThat(routeCacheRepository.findAll()).isEmpty();

		// L1에 저장되지 않았음 (loader가 null 반환 → Caffeine이 캐시하지 않음)
		String cacheKey = buildingA.getId() + ":" + buildingB.getId();
		assertThat(getL1(cacheKey)).isNull();

		assertThat(cnt("tmap.call.count")     - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.error")     - errorBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss")     - missBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_성공_동시10개요청TMAP1회호출")
	@Test
	void 경로조회_성공_동시10개요청TMAP1회호출() throws Exception {
		stubTmapOk(300);

		double callBefore = cnt("tmap.call.count");
		double missBefore = cnt("tmap.cache.miss");
		double hitBefore  = cnt("tmap.cache.hit");

		// 동일 건물 쌍으로 10개 스레드 동시 요청
		ExecutorService pool = Executors.newFixedThreadPool(10);
		List<Future<PedestrianRouteResponseDto>> futures = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			futures.add(pool.submit(() ->
				tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4")));
		}
		pool.shutdown();
		pool.awaitTermination(10, TimeUnit.SECONDS);

		List<PedestrianRouteResponseDto> results = new ArrayList<>();
		for (var f : futures) results.add(f.get());

		// 10개 모두 정상 응답
		assertThat(results).hasSize(10);
		assertThat(results).allSatisfy(r -> assertThat(r.getSource()).isIn("TMAP", "CACHE"));

		// Caffeine 중복 방지 → WireMock 1회만 호출
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		// loader 1회 실행 → call.count +1, cache.miss +1
		// loader 미실행 대기 스레드 9개 → cache.hit +9
		assertThat(cnt("tmap.call.count") - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss") - missBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.hit")  - hitBefore).isEqualTo(9.0);
	}

	@DisplayName("경로조회_성공_한도소진후다음날재시도")
	@Test
	void 경로조회_성공_한도소진후다음날재시도() throws Exception {
		// 오늘 한도 소진
		LocalDate today = LocalDate.now(clock);
		apiQuotaRepository.save(ApiQuota.builder()
			.quotaDate(today).used(10).uncachedUsed(0).limitCount(10).uncachedLimit(6).build());

		PedestrianRouteResponseDto first =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(first.getSource()).isEqualTo("FALLBACK");

		// 다음 날로 Clock 이동
		clock.advance(Duration.ofDays(1));
		stubTmapOk(300);

		double callBefore = cnt("tmap.call.count");

		PedestrianRouteResponseDto second =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		// 새 날짜 행 생성 → tryConsumeCached 성공 → TMAP 호출
		assertThat(second.getSource()).isEqualTo("TMAP");
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
		assertThat(cnt("tmap.call.count") - callBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_FALLBACK_TMAP429응답")
	@Test
	void 경로조회_FALLBACK_TMAP429응답() throws Exception {
		stubTmapStatus(429);

		double callBefore     = cnt("tmap.call.count");
		double errorBefore    = cnt("tmap.call.error");
		double missBefore     = cnt("tmap.cache.miss");
		double fallbackBefore = cnt("tmap.fallback.count");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		// 429는 500과 동일하게 WebClientResponseException → callTmap null → FALLBACK
		assertThat(result.getSource()).isEqualTo("FALLBACK");
		assertThat(cnt("tmap.call.count")     - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.error")     - errorBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss")     - missBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	@DisplayName("경로조회_FALLBACK_TMAP401응답")
	@Test
	void 경로조회_FALLBACK_TMAP401응답() throws Exception {
		stubTmapStatus(401);

		double callBefore     = cnt("tmap.call.count");
		double errorBefore    = cnt("tmap.call.error");
		double missBefore     = cnt("tmap.cache.miss");
		double fallbackBefore = cnt("tmap.fallback.count");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		// 401은 appKey 오류 — 500/429와 동일하게 FALLBACK 처리
		assertThat(result.getSource()).isEqualTo("FALLBACK");
		assertThat(cnt("tmap.call.count")     - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.error")     - errorBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss")     - missBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	/**
	 * 개강 첫 주 실제 요청량(1,191건) 기준 부하 시나리오.
	 * 15개 건물 쌍을 가중 분포로 반복 요청 → 쌍당 최초 1회만 TMAP 호출, 나머지는 캐시 적중.
	 * 콘솔에 TMAP 호출 수·캐시 적중률·실패 건수를 출력한다.
	 */
	@DisplayName("부하시나리오_1191건_캐시적중률검증")
	@Test
	void 부하시나리오_1191건_캐시적중률검증() throws Exception {
		stubTmapOk(300);

		// 15개 건물 쌍 생성

		int pairCount = 15;
		List<Long[]> pairs = new ArrayList<>();
		for (int i = 0; i < pairCount; i++) {
			double lat = 37.01 + i * 0.005;
			Building s = buildingRepository.save(
				Building.builder().name("출발" + i).latitude(lat).longitude(127.01).build());
			Building e = buildingRepository.save(
				Building.builder().name("도착" + i).latitude(lat).longitude(127.09).build());
			pairs.add(new Long[]{s.getId(), e.getId()});
		}

		// 한도를 충분히 높게 설정 (15쌍 초기 TMAP 호출 허용)
		LocalDate today = LocalDate.now(clock);
		apiQuotaRepository.save(ApiQuota.builder()
			.quotaDate(today).used(0).uncachedUsed(0).limitCount(2000).uncachedLimit(50).build());

		// 가중 분포 (합계 1,191건)
		int[] dist = {200, 150, 120, 100, 90, 80, 70, 60, 50, 50, 50, 50, 50, 50, 21};

		double callBefore     = cnt("tmap.call.count");
		double hitBefore      = cnt("tmap.cache.hit");
		double missBefore     = cnt("tmap.cache.miss");
		double fallbackBefore = cnt("tmap.fallback.count");

		int total = 0;
		for (int i = 0; i < pairCount; i++) {
			Long sId = pairs.get(i)[0], eId = pairs.get(i)[1];
			for (int j = 0; j < dist[i]; j++) {
				tmapRouteService.getRoute(buildDto(sId, eId, null, null), "1.2.3.4");
				total++;
			}
		}

		double tmapCalls  = cnt("tmap.call.count")    - callBefore;
		double cacheHits  = cnt("tmap.cache.hit")     - hitBefore;
		double cacheMiss  = cnt("tmap.cache.miss")    - missBefore;
		double fallbacks  = cnt("tmap.fallback.count") - fallbackBefore;
		double hitRate    = cacheHits / total * 100;

		System.out.println("\n========== 부하 시나리오 결과 ==========");
		System.out.printf("총 요청 수     : %d건%n",   total);
		System.out.printf("TMAP 실제 호출 : %.0f건%n", tmapCalls);
		System.out.printf("캐시 적중      : %.0f건%n", cacheHits);
		System.out.printf("캐시 미스      : %.0f건%n", cacheMiss);
		System.out.printf("Fallback       : %.0f건%n", fallbacks);
		System.out.printf("캐시 적중률    : %.1f%%%n",  hitRate);
		System.out.println("=========================================\n");

		assertThat(total).isEqualTo(1_191);
		assertThat((int) tmapCalls).isEqualTo(pairCount);
		assertThat((int) fallbacks).isEqualTo(0);
		assertThat(hitRate).isGreaterThan(90.0);
	}

	/**
	 * 응답 지연(6초) → responseTimeout(5초) 초과 → FALLBACK, tmap.call.error 증가.
	 * WireMock 고정 딜레이를 사용하므로 약 5~6초가 소요된다.
	 */
	@DisplayName("경로조회_FALLBACK_TMAP응답지연타임아웃")
	@Test
	void 경로조회_FALLBACK_TMAP응답지연타임아웃() throws Exception {
		wireMock.stubFor(post(urlPathEqualTo("/tmap/routes/pedestrian"))
			.willReturn(aResponse().withFixedDelay(6_000))); // 5초 타임아웃보다 1초 더

		double callBefore     = cnt("tmap.call.count");
		double errorBefore    = cnt("tmap.call.error");
		double missBefore     = cnt("tmap.cache.miss");
		double fallbackBefore = cnt("tmap.fallback.count");

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");
		assertThat(cnt("tmap.call.count")     - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.error")     - errorBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.cache.miss")     - missBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	// ================================================================ IP 제한 시나리오 ================================================================

	@DisplayName("IP제한_분당_초과시_429")
	@Test
	void IP제한_분당_초과시_429() throws Exception {
		stubTmapOk(200);

		// 분당 제한(2): 1번째·2번째 성공
		PedestrianRouteResponseDto r1 =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		PedestrianRouteResponseDto r2 =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		assertThat(r1.getSource()).isEqualTo("TMAP");
		assertThat(r2.getSource()).isEqualTo("TMAP");

		// 3번째 → 429
		assertThatThrownBy(() ->
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4"))
			.isInstanceOf(TooManyRequestsException.class);

		wireMock.verify(2, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
	}

	@DisplayName("IP제한_일일_초과시_429")
	@Test
	void IP제한_일일_초과시_429() throws Exception {
		stubTmapOk(200);

		// 일일 제한(4): 분당 2회씩 두 차례로 4건 소진
		for (int i = 0; i < 2; i++) {
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		}
		clock.advance(Duration.ofSeconds(61)); // 분당 윈도우 초기화
		for (int i = 0; i < 2; i++) {
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		}
		// 두 번째 묶음(3~4번째) 종료 후 분당 윈도우 초기화
		// → 분당 기록 0건, 일일 기록 4건(= 일일 한도)만 남은 상태에서 5번째 차단을 검증
		clock.advance(Duration.ofSeconds(61));

		// 5번째 → 분당 제한은 풀렸으나 일일 제한 초과 → 429
		assertThatThrownBy(() ->
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4"))
			.isInstanceOf(TooManyRequestsException.class);

		wireMock.verify(4, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
	}

	@DisplayName("IP제한_시간경과후_재허용")
	@Test
	void IP제한_시간경과후_재허용() throws Exception {
		stubTmapOk(200);

		// 분당 제한(2) 소진
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		assertThatThrownBy(() ->
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4"))
			.isInstanceOf(TooManyRequestsException.class);

		// 1분 초과 → 슬라이딩 윈도우 리셋
		clock.advance(Duration.ofSeconds(61));

		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("TMAP");
	}

	@DisplayName("IP제한_다른IP는_TMAP_경로_수신_전역한도_미소진")
	@Test
	void IP제한_다른IP는_TMAP_경로_수신_전역한도_미소진() throws Exception {
		stubTmapOk(200);

		// IP-A: 일일 제한(4) 소진 (분당 2회씩 2차례)
		for (int i = 0; i < 2; i++) {
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		}
		clock.advance(Duration.ofSeconds(61));
		for (int i = 0; i < 2; i++) {
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		}
		// 두 번째 묶음(3~4번째) 종료 후 분당 윈도우 초기화
		// → 분당 기록 0건, 일일 기록 4건(= 일일 한도)만 남은 상태에서 5번째 차단을 검증
		clock.advance(Duration.ofSeconds(61));

		// IP-A 5번째 → 분당 제한은 풀렸으나 일일 제한 초과 → 429
		assertThatThrownBy(() ->
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4"))
			.isInstanceOf(TooManyRequestsException.class);

		// IP-B: 정상 TMAP 응답
		PedestrianRouteResponseDto ipBResult =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "5.6.7.8");
		assertThat(ipBResult.getSource()).isEqualTo("TMAP");

		// 전역 uncached_used = 5 (A가 4 + B가 1), 6 미만으로 여유 있음
		LocalDate today = LocalDate.now(clock);
		ApiQuota quota = apiQuotaRepository.findById(today).orElseThrow();
		assertThat(quota.getUncachedUsed()).isEqualTo(5);
	}

	@DisplayName("IP제한_요청은_TMAP미호출_quota미차감")
	@Test
	void IP제한_요청은_TMAP미호출_quota미차감() throws Exception {
		stubTmapOk(200);

		// 분당 제한(2) 소진
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		double ipRejBefore  = cnt("tmap.uncached.ip.rejected");
		double callBefore   = cnt("tmap.call.count");

		// 3번째 → 429 (TMAP 미호출)
		assertThatThrownBy(() ->
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4"))
			.isInstanceOf(TooManyRequestsException.class);

		// WireMock 2회만 호출 (3번째 차단)
		wireMock.verify(2, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		// api_quota 차감 없음
		LocalDate today = LocalDate.now(clock);
		ApiQuota quota = apiQuotaRepository.findById(today).orElseThrow();
		assertThat(quota.getUncachedUsed()).isEqualTo(2);

		assertThat(cnt("tmap.uncached.ip.rejected") - ipRejBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.count") - callBefore).isEqualTo(0.0);
	}

	@DisplayName("IP제한_건물쌍_요청은_미적용")
	@Test
	void IP제한_건물쌍_요청은_미적용() throws Exception {
		stubTmapOk(200);

		// IP-A: 분당 제한 소진
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		// 건물 쌍 요청 → IP 제한 무관, 정상 처리
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		assertThat(result.getSource()).isIn("TMAP", "CACHE");
	}

	@DisplayName("IP제한_스냅_요청은_미적용")
	@Test
	void IP제한_스냅_요청은_미적용() throws Exception {
		stubTmapOk(200);

		// IP-A: 분당 제한 소진
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		// snap 요청 (A동 1m 거리) → handleBuildingPair 경유, IP 제한 무관
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), 37.05001, 127.05001), "1.2.3.4");

		assertThat(result.getSnapped()).isTrue();
		assertThat(result.getSource()).isIn("TMAP", "CACHE");
	}

	@DisplayName("IP제한_캠퍼스밖_요청은_미적용")
	@Test
	void IP제한_캠퍼스밖_요청은_미적용() throws Exception {
		stubTmapOk(200);

		// IP-A: 분당 제한(2) 소진
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		// 캠퍼스 밖 → outOfCampus FALLBACK, IP 제한과 무관 (handleCurrentLocation에서 early return)
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), 0.0, 0.0), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");
	}

	@DisplayName("IP제한_동시요청_정확히_limit건만_통과")
	@Test
	void IP제한_동시요청_정확히_limit건만_통과() throws Exception {
		stubTmapOk(200);
		int limit = 2; // uncached-ip-per-minute=2
		int threads = 6;

		java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(threads);
		java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
		AtomicInteger success  = new AtomicInteger(0);
		AtomicInteger rejected = new AtomicInteger(0);

		ExecutorService pool = Executors.newFixedThreadPool(threads);
		List<Future<?>> futures = new ArrayList<>();

		for (int i = 0; i < threads; i++) {
			futures.add(pool.submit(() -> {
				ready.countDown();
				try { start.await(); } catch (InterruptedException ignored) {}
				try {
					tmapRouteService.getRoute(
						buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
					success.incrementAndGet();
				} catch (TooManyRequestsException e) {
					rejected.incrementAndGet();
				} catch (Exception e) {
					throw new RuntimeException(e);
				}
			}));
		}

		ready.await();
		start.countDown();
		pool.shutdown();
		pool.awaitTermination(10, TimeUnit.SECONDS);

		for (Future<?> f : futures) f.get(); // 예외 전파

		assertThat(success.get()).isEqualTo(limit);
		assertThat(rejected.get()).isEqualTo(threads - limit);
	}

	@DisplayName("IP식별불가_제한없이_TMAP경로_수신_quota차감")
	@Test
	void IP식별불가_제한없이_TMAP경로_수신_quota차감() throws Exception {
		stubTmapOk(200);

		double ipUnidentifiedBefore = cnt("tmap.uncached.ip.unidentified");
		double ipRejectedBefore     = cnt("tmap.uncached.ip.rejected");

		// clientIp=null: 분당 제한(2)을 넘는 3번째 요청도 429 없이 TMAP 경로 수신
		for (int i = 0; i < 3; i++) {
			PedestrianRouteResponseDto r =
				tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), null);
			assertThat(r.getSource()).isEqualTo("TMAP");
		}

		// ip.unidentified 3 증가, ip.rejected 불변
		assertThat(cnt("tmap.uncached.ip.unidentified") - ipUnidentifiedBefore).isEqualTo(3.0);
		assertThat(cnt("tmap.uncached.ip.rejected")     - ipRejectedBefore).isEqualTo(0.0);

		// api_quota uncached_used 3 차감
		LocalDate today = LocalDate.now(clock);
		ApiQuota quota = apiQuotaRepository.findById(today).orElseThrow();
		assertThat(quota.getUncachedUsed()).isEqualTo(3);
	}

	@DisplayName("전역비캐시한도_소진시_FALLBACK_유지")
	@Test
	void 전역비캐시한도_소진시_FALLBACK_유지() throws Exception {
		stubTmapOk(200);

		// 서로 다른 IP 6개가 각 1건씩 → 전역 uncached_used = 6 = uncached-limit
		String[] ips = {"2.0.0.1", "2.0.0.2", "2.0.0.3", "2.0.0.4", "2.0.0.5", "2.0.0.6"};
		for (String ip : ips) {
			PedestrianRouteResponseDto r =
				tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), ip);
			assertThat(r.getSource()).isEqualTo("TMAP");
		}

		// 7번째 IP: 전역 한도 소진 → FALLBACK (429 아님)
		double uncachedRejBefore = cnt("tmap.uncached.rejected");
		PedestrianRouteResponseDto fallback =
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "2.0.0.7");

		assertThat(fallback.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(6, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		// 7번째 요청에서 전역 한도 초과로 uncachedRejected +1 (TooManyRequestsException이 아닌 FALLBACK)
		assertThat(cnt("tmap.uncached.rejected") - uncachedRejBefore).isEqualTo(1.0);
	}

	// ================================================================ #351 실패 표시 캐시 시나리오 ================================================================

	/**
	 * TMAP 장애 시 동시 요청이 실패 결과를 공유해 호출과 한도 차감이 1회인지 검증
	 */
	@DisplayName("TMAP장애_동시10개요청_TMAP1회호출")
	@Test
	void TMAP장애_동시10개요청_TMAP1회호출() throws Exception {
		// 500 + 300ms 지연
		wireMock.stubFor(post(urlPathEqualTo("/tmap/routes/pedestrian"))
			.willReturn(aResponse().withStatus(500).withFixedDelay(300)));

		double callBefore       = cnt("tmap.call.count");
		double suppressedBefore = cnt("tmap.call.suppressed");

		ExecutorService pool = Executors.newFixedThreadPool(10);
		List<Future<PedestrianRouteResponseDto>> futures = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			futures.add(pool.submit(() ->
				tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4")));
		}
		pool.shutdown();

		List<PedestrianRouteResponseDto> results = new ArrayList<>();
		for (var f : futures) results.add(f.get(30, TimeUnit.SECONDS));

		assertThat(wireMock.getAllServeEvents()).hasSize(1);
		assertThat(cnt("tmap.call.count")      - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.suppressed") - suppressedBefore).isEqualTo(9.0);
		assertThat(results).allSatisfy(r -> assertThat(r.getSource()).isEqualTo("FALLBACK"));

		// api_quota.used 1건만 차감
		LocalDate today = LocalDate.now(clock);
		ApiQuota quota = apiQuotaRepository.findById(today).orElseThrow();
		assertThat(quota.getUsed()).isEqualTo(1);
	}

	@DisplayName("TMAP장애_stale있을때_동시10개요청_CACHE반환")
	@Test
	void TMAP장애_stale있을때_동시10개요청_CACHE반환() throws Exception {
		insertExpiredL2Cache(VALID_CACHED_JSON);
		wireMock.stubFor(post(urlPathEqualTo("/tmap/routes/pedestrian"))
			.willReturn(aResponse().withStatus(500).withFixedDelay(300)));

		double callBefore       = cnt("tmap.call.count");
		double suppressedBefore = cnt("tmap.call.suppressed");
		double staleBefore      = cnt("tmap.cache.stale");

		ExecutorService pool = Executors.newFixedThreadPool(10);
		List<Future<PedestrianRouteResponseDto>> futures = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			futures.add(pool.submit(() ->
				tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4")));
		}
		pool.shutdown();

		List<PedestrianRouteResponseDto> results = new ArrayList<>();
		for (var f : futures) results.add(f.get(30, TimeUnit.SECONDS));

		// 1회 TMAP 호출(실패), 나머지 9건은 실패 표시로 차단
		assertThat(wireMock.getAllServeEvents()).hasSize(1);
		assertThat(cnt("tmap.call.count")      - callBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.suppressed") - suppressedBefore).isEqualTo(9.0);
		// 10개 모두 stale 캐시를 반환 (source="CACHE", travelTime=999)
		assertThat(results).allSatisfy(r -> assertThat(r.getSource()).isEqualTo("CACHE"));
		assertThat(results).allSatisfy(r -> assertThat(r.getTravelTime()).isEqualTo(999));
		assertThat(cnt("tmap.cache.stale") - staleBefore).isEqualTo(10.0);
	}

	@DisplayName("TMAP장애_실패직후_재요청_TMAP미호출")
	@Test
	void TMAP장애_실패직후_재요청_TMAP미호출() throws Exception {
		stubTmapStatus(500);

		// 1번째 요청: TMAP 호출 실패, 실패 표시 저장
		PedestrianRouteResponseDto first =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(first.getSource()).isEqualTo("FALLBACK");

		clearL1Cache();

		double callBefore       = cnt("tmap.call.count");
		double suppressedBefore = cnt("tmap.call.suppressed");

		// 2번째 요청: 실패 표시로 차단 — TMAP 미호출
		PedestrianRouteResponseDto second =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(second.getSource()).isEqualTo("FALLBACK");

		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
		assertThat(cnt("tmap.call.count")      - callBefore).isEqualTo(0.0);
		assertThat(cnt("tmap.call.suppressed") - suppressedBefore).isEqualTo(1.0);
	}

	@DisplayName("TMAP장애_실패표시_만료후_TMAP재호출")
	@Test
	void TMAP장애_실패표시_만료후_TMAP재호출() throws Exception {
		stubTmapStatus(500);

		// 실패 표시 저장
		tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");

		// 실패 표시 만료 시뮬레이션(캐시 직접 초기화) + TMAP 복구
		clearFailureCache();
		clearL1Cache();
		wireMock.resetAll();
		stubTmapOk(300);

		double callBefore = cnt("tmap.call.count");

		// 2번째 요청: 실패 표시 없음 → TMAP 정상 호출
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(result.getSource()).isEqualTo("TMAP");
		assertThat(result.getTravelTime()).isEqualTo(300);
		assertThat(cnt("tmap.call.count") - callBefore).isEqualTo(1.0);
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
	}

	@DisplayName("TMAP장애_다른건물쌍_정상호출")
	@Test
	void TMAP장애_다른건물쌍_정상호출() throws Exception {
		Building buildingC = buildingRepository.save(
			Building.builder().name("C동").latitude(37.07).longitude(127.07).build());
		Building buildingD = buildingRepository.save(
			Building.builder().name("D동").latitude(37.08).longitude(127.08).build());

		stubTmapStatus(500);

		// A→B 실패 → 실패 표시 저장
		PedestrianRouteResponseDto ab =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(ab.getSource()).isEqualTo("FALLBACK");

		// C→D: 다른 키 → 실패 표시 없음 → TMAP 정상 호출
		wireMock.resetAll();
		stubTmapOk(200);

		double callBefore = cnt("tmap.call.count");
		PedestrianRouteResponseDto cd =
			tmapRouteService.getRoute(buildDto(buildingC.getId(), buildingD.getId(), null, null), "1.2.3.4");
		assertThat(cd.getSource()).isEqualTo("TMAP");
		assertThat(cnt("tmap.call.count") - callBefore).isEqualTo(1.0);
	}

	@DisplayName("TMAP장애_features없음_실패표시저장")
	@Test
	void TMAP장애_features없음_실패표시저장() throws Exception {
		stubTmapEmptyFeatures();

		// 1번째 요청: features 없음 → 검증 실패 → 실패 표시 저장
		PedestrianRouteResponseDto first =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(first.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		clearL1Cache();

		double suppressedBefore = cnt("tmap.call.suppressed");

		// 2번째 요청: 실패 표시로 차단 — WireMock 여전히 1회
		PedestrianRouteResponseDto second =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(second.getSource()).isEqualTo("FALLBACK");

		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
		assertThat(cnt("tmap.call.suppressed") - suppressedBefore).isEqualTo(1.0);
	}

	@DisplayName("한도소진_실패표시_저장안됨")
	@Test
	void 한도소진_실패표시_저장안됨() throws Exception {
		// 한도 소진
		LocalDate today = LocalDate.now(clock);
		apiQuotaRepository.save(ApiQuota.builder()
			.quotaDate(today).used(10).uncachedUsed(0).limitCount(10).uncachedLimit(6).build());

		// 1번째 요청: 한도 소진 → FALLBACK, TMAP 미호출
		PedestrianRouteResponseDto first =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(first.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(0, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		// 실패 표시 캐시 비어 있음 (한도 소진은 실패 표시로 저장 안 함)
		String cacheKey = buildingA.getId() + ":" + buildingB.getId();
		CaffeineCache failureCache = (CaffeineCache) cacheManager.getCache(CacheConfig.ROUTE_FAILURE_CACHE);
		assertThat(failureCache.getNativeCache().getIfPresent(cacheKey)).isNull();

		// 다음 날로 이동해 한도 초기화
		clock.advance(Duration.ofDays(1));
		clearL1Cache();
		stubTmapOk(300);

		double callBefore = cnt("tmap.call.count");

		// 2번째 요청: 실패 표시 없음 → 한도 초기화 후 TMAP 정상 호출
		PedestrianRouteResponseDto second =
			tmapRouteService.getRoute(buildDto(buildingA.getId(), buildingB.getId(), null, null), "1.2.3.4");
		assertThat(second.getSource()).isEqualTo("TMAP");
		assertThat(cnt("tmap.call.count") - callBefore).isEqualTo(1.0);
	}

	@DisplayName("실패표시캐시_TTL_30초_검증")
	@Test
	void 실패표시캐시_TTL_30초_검증() {
		CaffeineCache failureCache = (CaffeineCache) cacheManager.getCache(CacheConfig.ROUTE_FAILURE_CACHE);
		assertThat(failureCache).isNotNull();
		var nativeCache = failureCache.getNativeCache();
		Duration ttl = nativeCache.policy().expireAfterWrite()
			.orElseThrow(() -> new AssertionError("expireAfterWrite 정책이 없음"))
			.getExpiresAfter();
		assertThat(ttl).isEqualTo(Duration.ofSeconds(30));
	}

	// ================================================================ #360 건물→현재위치 시나리오 ================================================================

	@DisplayName("건물→현재위치_비캐시_TMAP요청본문_좌표이름검증")
	@Test
	void 건물_현재위치_비캐시_TMAP요청본문검증() throws Exception {
		stubTmapOk(200);

		tmapRouteService.getRoute(buildDtoEndCoords(buildingA.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		// TMAP 요청 본문: startX/Y = 출발 건물(A동), endX/Y = 현재 위치, 이름도 올바른지 검증
		wireMock.verify(1, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian"))
			.withRequestBody(matchingJsonPath("$[?(@.startX == 127.05)]"))
			.withRequestBody(matchingJsonPath("$[?(@.startY == 37.05)]"))
			.withRequestBody(matchingJsonPath("$[?(@.endX == " + UNCACHED_LON + ")]"))
			.withRequestBody(matchingJsonPath("$[?(@.endY == " + UNCACHED_LAT + ")]"))
			.withRequestBody(matchingJsonPath("$[?(@.startName == 'A동')]"))
			.withRequestBody(matchingJsonPath("$[?(@.endName == '현재위치')]"))
		);
	}

	@DisplayName("건물→현재위치_스냅_건물쌍캐시사용_snappedBuilding도착쪽확인")
	@Test
	void 건물_현재위치_스냅_건물쌍캐시사용() throws Exception {
		stubTmapOk(300);

		double snappedBefore = cnt("tmap.snapped.count");
		double callBefore    = cnt("tmap.call.count");

		// buildingB 출발, buildingA(37.05, 127.05)에서 ~1m 거리를 도착 현재 위치로
		// → snap 발생, snappedBuilding = buildingA (도착 쪽)
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDtoEndCoords(buildingB.getId(), 37.05001, 127.05001), "1.2.3.4");

		assertThat(result.getSnapped()).isTrue();
		assertThat(result.getSnappedBuilding()).isNotNull();
		assertThat(result.getSnappedBuilding().getId()).isEqualTo(buildingA.getId());
		assertThat(result.getSource()).isEqualTo("TMAP");

		assertThat(cnt("tmap.snapped.count") - snappedBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.call.count")    - callBefore).isEqualTo(1.0);

		// handleBuildingPair 경유 → 건물 쌍 캐시(B→A)에 저장됐는지 확인
		String cacheKey = buildingB.getId() + ":" + buildingA.getId();
		assertThat(getL1(cacheKey)).isNotNull();
	}

	@DisplayName("건물→현재위치_캠퍼스밖_FALLBACK_LineString좌표순서확인")
	@Test
	void 건물_현재위치_캠퍼스밖_FALLBACK() throws Exception {
		double outBefore      = cnt("tmap.out.of.campus");
		double fallbackBefore = cnt("tmap.fallback.count");

		// buildingA 출발, 캠퍼스 밖(0.0, 0.0) 도착 현재 위치
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDtoEndCoords(buildingA.getId(), 0.0, 0.0), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(0, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));

		assertThat(cnt("tmap.out.of.campus")  - outBefore).isEqualTo(1.0);
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);

		// LineString 좌표: 출발(buildingA 경도·위도) → 도착(현재위치 0.0, 0.0)
		@SuppressWarnings("unchecked")
		Map<String, Object> lineStringFeature = result.getFeatures().stream()
			.filter(f -> "LineString".equals(((java.util.Map<?, ?>) f.get("geometry")).get("type")))
			.findFirst().orElseThrow();
		@SuppressWarnings("unchecked")
		List<List<Double>> coords = (List<List<Double>>)
			((java.util.Map<?, ?>) lineStringFeature.get("geometry")).get("coordinates");

		assertThat(coords.get(0).get(0)).isEqualTo(127.05); // 출발 경도 = buildingA.longitude
		assertThat(coords.get(0).get(1)).isEqualTo(37.05);  // 출발 위도 = buildingA.latitude
		assertThat(coords.get(1).get(0)).isEqualTo(0.0);    // 도착 경도 = 현재위치
		assertThat(coords.get(1).get(1)).isEqualTo(0.0);    // 도착 위도 = 현재위치
	}

	@DisplayName("건물→현재위치_스냅건물이_출발건물과_동일시_FALLBACK")
	@Test
	void 건물_현재위치_스냅건물이_출발건물과_동일시_FALLBACK() throws Exception {
		double fallbackBefore = cnt("tmap.fallback.count");

		// buildingA 출발, buildingA(37.05, 127.05)에서 ~1m 거리를 도착 현재 위치
		// → snap 발생 → snappedBuilding = buildingA = 출발 건물 → FALLBACK
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDtoEndCoords(buildingA.getId(), 37.05001, 127.05001), "1.2.3.4");

		assertThat(result.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(0, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
		assertThat(cnt("tmap.fallback.count") - fallbackBefore).isEqualTo(1.0);
	}

	@DisplayName("건물→현재위치_현재위치출발과_IP제한_공유")
	@Test
	void 건물_현재위치_현재위치출발과_IP제한_공유() throws Exception {
		stubTmapOk(200);

		// 현재 위치 출발로 분당 제한(2) 소진
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");
		tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4");

		// 건물 → 현재 위치로 같은 IP 제한 초과 → 429
		assertThatThrownBy(() ->
			tmapRouteService.getRoute(buildDtoEndCoords(buildingA.getId(), UNCACHED_LAT, UNCACHED_LON), "1.2.3.4"))
			.isInstanceOf(TooManyRequestsException.class);

		wireMock.verify(2, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
	}

	@DisplayName("건물→현재위치_전역비캐시한도소진시_FALLBACK")
	@Test
	void 건물_현재위치_전역비캐시한도소진시_FALLBACK() throws Exception {
		stubTmapOk(200);

		// 서로 다른 IP 6개가 각 1건씩 → 전역 uncached_used = 6 = uncached-limit
		String[] ips = {"2.0.0.1", "2.0.0.2", "2.0.0.3", "2.0.0.4", "2.0.0.5", "2.0.0.6"};
		for (String ip : ips) {
			tmapRouteService.getRoute(buildDto(null, buildingB.getId(), UNCACHED_LAT, UNCACHED_LON), ip);
		}

		double uncachedRejBefore = cnt("tmap.uncached.rejected");

		// 건물 → 현재 위치 요청 → 전역 한도 소진 → FALLBACK (429 아님)
		PedestrianRouteResponseDto result =
			tmapRouteService.getRoute(buildDtoEndCoords(buildingA.getId(), UNCACHED_LAT, UNCACHED_LON), "2.0.0.7");

		assertThat(result.getSource()).isEqualTo("FALLBACK");
		wireMock.verify(6, postRequestedFor(urlPathEqualTo("/tmap/routes/pedestrian")));
		assertThat(cnt("tmap.uncached.rejected") - uncachedRejBefore).isEqualTo(1.0);
	}
}
