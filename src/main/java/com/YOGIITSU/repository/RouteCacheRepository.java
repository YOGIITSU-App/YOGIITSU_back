package com.YOGIITSU.repository;

import com.YOGIITSU.entity.RouteCache;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface RouteCacheRepository extends JpaRepository<RouteCache, Long> {

	@Query("""
		SELECT r FROM RouteCache r
		WHERE r.startBuildingId = :startId
		  AND r.endBuildingId   = :endId
		  AND r.expiresAt       > :now
		""")
	Optional<RouteCache> findValidCache(
		@Param("startId") Long startId,
		@Param("endId") Long endId,
		@Param("now") LocalDateTime now
	);

	@Query("""
		SELECT r FROM RouteCache r
		WHERE r.startBuildingId = :startId
		  AND r.endBuildingId   = :endId
		""")
	Optional<RouteCache> findStaleCache(
		@Param("startId") Long startId,
		@Param("endId") Long endId
	);

	/**
	 * 건물 쌍 캐시 upsert.
	 * 같은 건물 쌍이 이미 존재하면 response_json과 expires_at을 갱신한다.
	 */
	@Modifying
	@Transactional
	@Query(value = """
		INSERT INTO route_cache (start_building_id, end_building_id, response_json, created_at, expires_at)
		VALUES (:startId, :endId, :responseJson, :now, :expiresAt)
		ON DUPLICATE KEY UPDATE
		  response_json = VALUES(response_json),
		  expires_at    = VALUES(expires_at)
		""", nativeQuery = true)
	void upsert(
		@Param("startId") Long startId,
		@Param("endId") Long endId,
		@Param("responseJson") String responseJson,
		@Param("now") LocalDateTime now,
		@Param("expiresAt") LocalDateTime expiresAt
	);
}