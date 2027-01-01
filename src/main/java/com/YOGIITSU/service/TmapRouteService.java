package com.YOGIITSU.service;

import com.YOGIITSU.config.CacheConfig;
import com.YOGIITSU.config.TmapProperties;
import com.YOGIITSU.dto.RequestDto.PedestrianRouteRequestDto;
import com.YOGIITSU.dto.ResponseDto.PedestrianRouteResponseDto;
import com.YOGIITSU.dto.ResponseDto.SnappedBuildingDto;
import com.YOGIITSU.entity.Building;
import com.YOGIITSU.entity.RouteCache;
import com.YOGIITSU.exception.ErrorCode;
import com.YOGIITSU.exception.auth.TooManyRequestsException;
import com.YOGIITSU.exception.building.BuildingNotFoundException;
import com.YOGIITSU.exception.system.SystemException;
import com.YOGIITSU.security.AttemptLimiter;
import com.YOGIITSU.repository.ApiQuotaRepository;
import com.YOGIITSU.repository.BuildingRepository;
import com.YOGIITSU.repository.RouteCacheRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

@Slf4j
@Service
@RequiredArgsConstructor
public class TmapRouteService {

	private final CacheManager cacheManager;
	private final BuildingRepository buildingRepository;
	private final BuildingLookupService buildingLookupService;
	private final ApiQuotaRepository apiQuotaRepository;
	private final RouteCacheRepository routeCacheRepository;
	private final WebClient tmapWebClient;
	private final TmapProperties tmapProperties;
	private final MeterRegistry meterRegistry;
	private final ObjectMapper objectMapper;
	private final Clock clock;
	private final AttemptLimiter attemptLimiter;

	private Counter tmapCallCount;
	private Counter tmapCallError;
	private Counter cacheHit;
	private Counter cacheMiss;
	private Counter cacheStale;
	private Counter fallbackCount;
	private Counter outOfCampus;
	private Counter uncachedRejected;
	private Counter snappedCount;
	private Counter ipRejected;
	private Counter ipUnidentified;
	private Counter suppressedCount;

	@PostConstruct
	void initMetrics() {
		tmapCallCount    = Counter.builder("tmap.call.count").register(meterRegistry);
		tmapCallError    = Counter.builder("tmap.call.error").register(meterRegistry);
		cacheHit         = Counter.builder("tmap.cache.hit").register(meterRegistry);
		cacheMiss        = Counter.builder("tmap.cache.miss").register(meterRegistry);
		cacheStale       = Counter.builder("tmap.cache.stale").register(meterRegistry);
		fallbackCount    = Counter.builder("tmap.fallback.count").register(meterRegistry);
		outOfCampus      = Counter.builder("tmap.out.of.campus").register(meterRegistry);
		uncachedRejected = Counter.builder("tmap.uncached.rejected").register(meterRegistry);
		snappedCount     = Counter.builder("tmap.snapped.count").register(meterRegistry);
		// IP 제한으로 거부된 건수 (tmap.uncached.rejected와 구분)
		ipRejected       = Counter.builder("tmap.uncached.ip.rejected").register(meterRegistry);
		// IP를 식별하지 못해 제한을 건너뛴 건수 — 지속적으로 증가하면 nginx 설정 확인 필요
		ipUnidentified   = Counter.builder("tmap.uncached.ip.unidentified").register(meterRegistry);
		// 실패 표시로 차단해 TMAP 호출을 생략한 건수
		suppressedCount  = Counter.builder("tmap.call.suppressed").register(meterRegistry);
	}

	/** TMAP 비캐시 흐름에서 출발·도착 좌표와 이름을 묶어 전달하는 값 객체 */
	private record RoutePoint(double lon, double lat, String name) {}

	public PedestrianRouteResponseDto getRoute(PedestrianRouteRequestDto req, String clientIp) {
		if (req.getStartBuildingId() == null) {
			// 현재 위치 출발
			Building endBuilding = buildingRepository.findById(req.getEndBuildingId())
				.orElseThrow(() -> new BuildingNotFoundException(req.getEndBuildingId()));
			return handleCurrentLocation(req.getStartLatitude(), req.getStartLongitude(), endBuilding, true, clientIp);
		}

		if (req.getEndBuildingId() == null) {
			// 현재 위치 도착
			Building startBuilding = buildingRepository.findById(req.getStartBuildingId())
				.orElseThrow(() -> new BuildingNotFoundException(req.getStartBuildingId()));
			return handleCurrentLocation(req.getEndLatitude(), req.getEndLongitude(), startBuilding, false, clientIp);
		}

		// 건물 → 건물
		Building startBuilding = buildingRepository.findById(req.getStartBuildingId())
			.orElseThrow(() -> new BuildingNotFoundException(req.getStartBuildingId()));
		Building endBuilding = buildingRepository.findById(req.getEndBuildingId())
			.orElseThrow(() -> new BuildingNotFoundException(req.getEndBuildingId()));
		return handleBuildingPair(startBuilding, endBuilding, false, null);
	}

	/**
	 * 현재 위치(출발 또는 도착)가 포함된 경로를 처리한다.
	 *
	 * @param currentLat    현재 위치 위도
	 * @param currentLon    현재 위치 경도
	 * @param fixedBuilding 현재 위치의 반대편 건물 (출발 또는 도착)
	 * @param currentIsStart true=현재위치 출발, false=현재위치 도착
	 */
	private PedestrianRouteResponseDto handleCurrentLocation(
		double currentLat, double currentLon, Building fixedBuilding, boolean currentIsStart, String clientIp) {

		if (fixedBuilding.getLatitude() == null || fixedBuilding.getLongitude() == null) {
			log.error("건물 좌표 누락: id={}", fixedBuilding.getId());
			throw new SystemException(ErrorCode.INTERNAL_SERVER_ERROR, "buildingId=" + fixedBuilding.getId());
		}

		RoutePoint currentPt = new RoutePoint(currentLon, currentLat, "현재위치");
		RoutePoint fixedPt   = new RoutePoint(fixedBuilding.getLongitude(), fixedBuilding.getLatitude(), fixedBuilding.getName());
		RoutePoint startPt   = currentIsStart ? currentPt : fixedPt;
		RoutePoint endPt     = currentIsStart ? fixedPt   : currentPt;

		if (!isInsideCampus(currentLat, currentLon)) {
			outOfCampus.increment();
			fallbackCount.increment();
			return buildFallback(startPt.lon(), startPt.lat(), startPt.name(),
				endPt.lon(), endPt.lat(), endPt.name(), false, null);
		}

		Optional<Building> nearest = buildingLookupService.findNearestWithinThreshold(
			currentLat, currentLon, tmapProperties.getSnapThresholdMeters());

		if (nearest.isPresent()) {
			Building snappedBuilding = nearest.get();
			snappedCount.increment();

			SnappedBuildingDto snappedDto = SnappedBuildingDto.builder()
				.id(snappedBuilding.getId())
				.name(snappedBuilding.getName())
				.latitude(snappedBuilding.getLatitude())
				.longitude(snappedBuilding.getLongitude())
				.build();

			if (snappedBuilding.getId().equals(fixedBuilding.getId())) {
				fallbackCount.increment();
				return buildFallback(startPt.lon(), startPt.lat(), startPt.name(),
					endPt.lon(), endPt.lat(), endPt.name(), true, snappedDto);
			}

			Building pairStart = currentIsStart ? snappedBuilding : fixedBuilding;
			Building pairEnd   = currentIsStart ? fixedBuilding   : snappedBuilding;
			return handleBuildingPair(pairStart, pairEnd, true, snappedDto);
		}

		return handleUncached(startPt, endPt, clientIp);
	}

	private PedestrianRouteResponseDto handleBuildingPair(Building startBuilding, Building endBuilding,
														   boolean snapped, SnappedBuildingDto snappedDto) {
		// 좌표 null 검증
		if (startBuilding.getLatitude() == null || startBuilding.getLongitude() == null
			|| endBuilding.getLatitude() == null || endBuilding.getLongitude() == null) {
			log.error("건물 좌표 누락: startId={}, endId={}", startBuilding.getId(), endBuilding.getId());
			throw new SystemException(ErrorCode.INTERNAL_SERVER_ERROR,
				"startId=" + startBuilding.getId() + ", endId=" + endBuilding.getId());
		}

		// 출발 == 도착: TMAP 호출 없이 직선 FALLBACK
		if (startBuilding.getId().equals(endBuilding.getId())) {
			fallbackCount.increment();
			return buildFallback(
				startBuilding.getLongitude(), startBuilding.getLatitude(), startBuilding.getName(),
				endBuilding.getLongitude(), endBuilding.getLatitude(), endBuilding.getName(),
				snapped, snappedDto);
		}

		String key = startBuilding.getId() + ":" + endBuilding.getId();
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		Cache<Object, Object> nativeCache = getNativeCache();

		// L1 확인
		String json = (String) nativeCache.getIfPresent(key);
		if (json != null) {
			cacheHit.increment();
			PedestrianRouteResponseDto result = parseAndBuild(json, "CACHE", snapped, snappedDto);
			if (result != null) return result;
			fallbackCount.increment();
			return buildFallback(
				startBuilding.getLongitude(), startBuilding.getLatitude(), startBuilding.getName(),
				endBuilding.getLongitude(), endBuilding.getLatitude(), endBuilding.getName(),
				snapped, snappedDto);
		}

		// L1 미스 — Caffeine get으로 동시 요청 중복 방지.
		// 같은 키로 대기하다 loader를 실행하지 않은 스레드는 sourceRef가 기본값 "CACHE"를 유지한다.
		AtomicReference<String> sourceRef = new AtomicReference<>("CACHE");
		Cache<Object, Object> failureCache = getFailureNativeCache();
		json = (String) nativeCache.get(key, k -> {
			// L2 확인
			try {
				Optional<RouteCache> cached = routeCacheRepository.findValidCache(
					startBuilding.getId(), endBuilding.getId(), now);
				if (cached.isPresent()) {
					return cached.get().getResponseJson();
				}
			} catch (Exception e) {
				log.error("L2 캐시 조회 실패: key={}", k, e);
				return null;
			}

			// L1·L2 모두 미스
			cacheMiss.increment();

			// 실패 표시 확인: 한도 차감 전에 확인해 불필요한 TMAP 호출 차단
			if (failureCache.getIfPresent(k) != null) {
				suppressedCount.increment();
				return null;
			}

			try {
				apiQuotaRepository.ensureTodayRow(today,
					tmapProperties.getDailyLimit(), tmapProperties.getUncachedLimit());
				if (apiQuotaRepository.tryConsumeCached(today) == 0) {
					// 한도 소진 — TMAP을 호출하지 않았으므로 실패 표시 저장 안 함
					return null;
				}
			} catch (Exception e) {
				log.error("API 한도 차감 실패: today={}", today, e);
				// DB 오류 — TMAP을 호출하지 않았으므로 실패 표시 저장 안 함
				return null;
			}

			// 한도 차감과 기준을 맞추기 위해 호출 시도 시점에 카운트
			tmapCallCount.increment();
			String tmapJson = callTmap(
				startBuilding.getLongitude(), startBuilding.getLatitude(), startBuilding.getName(),
				endBuilding.getLongitude(), endBuilding.getLatitude(), endBuilding.getName());
			if (tmapJson == null) {
				// TMAP 호출 실패(타임아웃, 4xx, 5xx) → 실패 표시 저장
				failureCache.put(k, Boolean.TRUE);
				return null;
			}

			// 잘못된 응답이 L1/L2에 저장되지 않도록 캐시 저장 전 검증
			if (!validateTmapResponse(tmapJson)) {
				log.error("TMAP 응답 검증 실패 (features 없음): key={}", k);
				tmapCallError.increment();
				// 응답 검증 실패 → 실패 표시 저장
				failureCache.put(k, Boolean.TRUE);
				return null;
			}

			try {
				routeCacheRepository.upsert(
					startBuilding.getId(), endBuilding.getId(),
					tmapJson, now, now.plusDays(7));
			} catch (Exception e) {
				log.error("RouteCache upsert 실패 (TMAP 결과는 반환): key={}", k, e);
			}

			// loader를 실제로 실행해 TMAP을 호출하고 성공한 스레드만 TMAP으로 변경
			sourceRef.set("TMAP");
			return tmapJson;
		});

		if (json != null) {
			if ("CACHE".equals(sourceRef.get())) cacheHit.increment();
			PedestrianRouteResponseDto result = parseAndBuild(json, sourceRef.get(), snapped, snappedDto);
			if (result != null) return result;
			fallbackCount.increment();
			return buildFallback(
				startBuilding.getLongitude(), startBuilding.getLatitude(), startBuilding.getName(),
				endBuilding.getLongitude(), endBuilding.getLatitude(), endBuilding.getName(),
				snapped, snappedDto);
		}

		// null — stale 캐시 또는 FALLBACK
		try {
			Optional<RouteCache> stale = routeCacheRepository.findStaleCache(
				startBuilding.getId(), endBuilding.getId());
			if (stale.isPresent()) {
				cacheStale.increment();
				PedestrianRouteResponseDto result =
					parseAndBuild(stale.get().getResponseJson(), "CACHE", snapped, snappedDto);
				if (result != null) return result;
				// stale JSON 파싱 실패 시 FALLBACK으로 낙하
			}
		} catch (Exception e) {
			log.error("stale 캐시 처리 실패: key={}", key, e);
		}

		fallbackCount.increment();
		return buildFallback(
			startBuilding.getLongitude(), startBuilding.getLatitude(), startBuilding.getName(),
			endBuilding.getLongitude(), endBuilding.getLatitude(), endBuilding.getName(),
			snapped, snappedDto);
	}

	private PedestrianRouteResponseDto handleUncached(RoutePoint start, RoutePoint end, String clientIp) {
		// IP별 제한 (DB 한도 차감 전) — 일일 제한은 KST 자정이 아닌 최근 24시간 슬라이딩 윈도우
		if (clientIp == null) {
			ipUnidentified.increment();
		} else {
			boolean allowed = attemptLimiter.tryConsume(
				"route-uncached:" + clientIp,
				new AttemptLimiter.LimitRule(tmapProperties.getUncachedIpPerMinute(), Duration.ofMinutes(1)),
				new AttemptLimiter.LimitRule(tmapProperties.getUncachedIpPerDay(), Duration.ofDays(1))
			);
			if (!allowed) {
				ipRejected.increment();
				throw new TooManyRequestsException("길찾기 요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.");
			}
		}

		LocalDate today = LocalDate.now(clock);

		try {
			apiQuotaRepository.ensureTodayRow(today,
				tmapProperties.getDailyLimit(), tmapProperties.getUncachedLimit());
			if (apiQuotaRepository.tryConsumeUncached(today) == 0) {
				uncachedRejected.increment();
				fallbackCount.increment();
				return buildFallback(start.lon(), start.lat(), start.name(),
					end.lon(), end.lat(), end.name(), false, null);
			}
		} catch (Exception e) {
			log.error("비캐시 흐름 한도 차감 실패: today={}", today, e);
			fallbackCount.increment();
			return buildFallback(start.lon(), start.lat(), start.name(),
				end.lon(), end.lat(), end.name(), false, null);
		}

		// 한도 차감과 기준을 맞추기 위해 호출 시도 시점에 카운트
		tmapCallCount.increment();
		String json = callTmap(start.lon(), start.lat(), start.name(), end.lon(), end.lat(), end.name());

		if (json == null) {
			fallbackCount.increment();
			return buildFallback(start.lon(), start.lat(), start.name(),
				end.lon(), end.lat(), end.name(), false, null);
		}

		if (!validateTmapResponse(json)) {
			log.error("TMAP 응답 검증 실패 (features 없음): startName={}, endName={}", start.name(), end.name());
			tmapCallError.increment();
			fallbackCount.increment();
			return buildFallback(start.lon(), start.lat(), start.name(),
				end.lon(), end.lat(), end.name(), false, null);
		}

		PedestrianRouteResponseDto result = parseAndBuild(json, "TMAP", false, null);
		if (result != null) return result;
		fallbackCount.increment();
		return buildFallback(start.lon(), start.lat(), start.name(),
			end.lon(), end.lat(), end.name(), false, null);
	}

	private String callTmap(double startX, double startY, String startName,
							 double endX, double endY, String endName) {
		try {
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("startX", startX);
			body.put("startY", startY);
			body.put("endX", endX);
			body.put("endY", endY);
			body.put("startName", startName);
			body.put("endName", endName);
			body.put("reqCoordType", "WGS84GEO");
			body.put("resCoordType", "WGS84GEO");
			body.put("searchOption", "0");
			body.put("sort", "index");

			return tmapWebClient.post()
				.uri("/tmap/routes/pedestrian?version=1")
				.contentType(MediaType.APPLICATION_JSON)
				.bodyValue(body)
				.retrieve()
				.bodyToMono(String.class)
				.block();
		} catch (Exception e) {
			log.error("TMAP 보행자 경로 호출 실패: startName={}, endName={}", startName, endName, e);
			tmapCallError.increment();
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	private boolean validateTmapResponse(String json) {
		try {
			Map<String, Object> responseMap = objectMapper.readValue(json,
				new TypeReference<Map<String, Object>>() {});
			Object features = responseMap.get("features");
			if (!(features instanceof List) || ((List<?>) features).isEmpty()) return false;
			// null 요소 및 geometry 구조 누락 응답이 캐시에 저장되지 않도록 검증
			for (Object feature : (List<?>) features) {
				if (!(feature instanceof Map)) return false;
				if (((Map<?, ?>) feature).get("geometry") == null) return false;
			}
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	@SuppressWarnings("unchecked")
	private PedestrianRouteResponseDto parseAndBuild(String json, String source,
													  boolean snapped, SnappedBuildingDto snappedDto) {
		try {
			Map<String, Object> responseMap = objectMapper.readValue(json,
				new TypeReference<Map<String, Object>>() {});
			List<Map<String, Object>> features =
				(List<Map<String, Object>>) responseMap.get("features");

			int travelTime = 0;
			if (features != null && !features.isEmpty()) {
				Map<String, Object> props = (Map<String, Object>) features.get(0).get("properties");
				if (props != null && props.get("totalTime") instanceof Number n) {
					travelTime = n.intValue();
				}
			}

			return PedestrianRouteResponseDto.builder()
				.source(source)
				.travelTime(travelTime)
				.features(features)
				.snapped(snapped)
				.snappedBuilding(snappedDto)
				.build();
		} catch (Exception e) {
			log.error("TMAP 응답 파싱 실패: source={}", source, e);
			return null;
		}
	}

	private PedestrianRouteResponseDto buildFallback(double startX, double startY, String startName,
													  double endX, double endY, String endName,
													  boolean snapped, SnappedBuildingDto snappedDto) {
		double dist = haversineMeters(startY, startX, endY, endX);
		int distInt = (int) Math.round(dist);
		int travelTime = (int) Math.ceil(dist / 1.4);

		List<Map<String, Object>> features = List.of(
			Map.of(
				"type", "Feature",
				"geometry", Map.of("type", "Point", "coordinates", List.of(startX, startY)),
				"properties", Map.of(
					"index", 0, "pointType", "SP", "turnType", 200,
					"name", startName, "totalTime", travelTime, "totalDistance", distInt)
			),
			Map.of(
				"type", "Feature",
				"geometry", Map.of("type", "LineString",
					"coordinates", List.of(List.of(startX, startY), List.of(endX, endY))),
				"properties", Map.of(
					"index", 1, "lineIndex", 0,
					"description", "직선 경로(경로 안내 불가)", "distance", distInt, "time", travelTime)
			),
			Map.of(
				"type", "Feature",
				"geometry", Map.of("type", "Point", "coordinates", List.of(endX, endY)),
				"properties", Map.of(
					"index", 2, "pointType", "EP", "turnType", 201, "name", endName)
			)
		);

		return PedestrianRouteResponseDto.builder()
			.source("FALLBACK")
			.travelTime(travelTime)
			.features(features)
			.snapped(snapped)
			.snappedBuilding(snappedDto)
			.build();
	}

	private boolean isInsideCampus(double lat, double lon) {
		TmapProperties.Campus c = tmapProperties.getCampus();
		return lat >= c.getLatMin() && lat <= c.getLatMax()
			&& lon >= c.getLonMin() && lon <= c.getLonMax();
	}

	private double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
		final double R = 6_371_000.0;
		double dLat = Math.toRadians(lat2 - lat1);
		double dLon = Math.toRadians(lon2 - lon1);
		double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
			+ Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
			* Math.sin(dLon / 2) * Math.sin(dLon / 2);
		return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
	}

	private Cache<Object, Object> getNativeCache() {
		CaffeineCache caffeineCache = (CaffeineCache) cacheManager.getCache(CacheConfig.ROUTE_CACHE);
		return caffeineCache.getNativeCache();
	}

	private Cache<Object, Object> getFailureNativeCache() {
		CaffeineCache caffeineCache = (CaffeineCache) cacheManager.getCache(CacheConfig.ROUTE_FAILURE_CACHE);
		return caffeineCache.getNativeCache();
	}
}
