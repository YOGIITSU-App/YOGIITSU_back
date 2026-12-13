package com.YOGIITSU.repository;

import com.YOGIITSU.entity.ApiQuota;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ApiQuotaRepository extends JpaRepository<ApiQuota, LocalDate> {

	/**
	 * 오늘 날짜 행이 없으면 생성, 있으면 그대로 유지한다.
	 * limit_count/uncached_limit은 최초 생성 시에만 설정되며 하루 중 변경은 다음 날 반영된다.
	 */
	@Modifying
	@Transactional
	@Query(value = """
		INSERT INTO api_quota (quota_date, used, uncached_used, limit_count, uncached_limit)
		VALUES (:today, 0, 0, :limitCount, :uncachedLimit)
		ON DUPLICATE KEY UPDATE quota_date = quota_date
		""", nativeQuery = true)
	void ensureTodayRow(
		@Param("today") LocalDate today,
		@Param("limitCount") int limitCount,
		@Param("uncachedLimit") int uncachedLimit
	);

	/**
	 * 건물 쌍 요청 한도 차감.
	 * @return 1=차감 성공, 0=한도 초과
	 */
	@Modifying
	@Transactional
	@Query(value = """
		UPDATE api_quota
		SET used = used + 1
		WHERE quota_date = :today AND used < limit_count
		""", nativeQuery = true)
	int decrementForCached(@Param("today") LocalDate today);

	/**
	 * 비캐시 요청 한도 차감 (used, uncached_used 단일 UPDATE).
	 * @return 1=차감 성공, 0=한도 초과
	 */
	@Modifying
	@Transactional
	@Query(value = """
		UPDATE api_quota
		SET used = used + 1, uncached_used = uncached_used + 1
		WHERE quota_date = :today
		  AND used < limit_count
		  AND uncached_used < uncached_limit
		""", nativeQuery = true)
	int decrementForUncached(@Param("today") LocalDate today);
}