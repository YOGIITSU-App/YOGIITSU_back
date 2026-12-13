package com.YOGIITSU.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/**
 * 건물 쌍 기반 길찾기 결과 L2 캐시
 * response_json에는 TMAP 원본(features, travelTime)만 저장한다.
 * 만료된 행은 삭제하지 않고 TMAP 장애 시 stale 응답으로 활용한다.
 */
@Entity
@Table(
	name = "route_cache",
	uniqueConstraints = @UniqueConstraint(
		name = "uq_building_pair",
		columnNames = {"start_building_id", "end_building_id"}
	),
	indexes = @Index(name = "idx_expires_at", columnList = "expires_at")
)
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RouteCache {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "start_building_id", nullable = false)
	private Long startBuildingId;

	@Column(name = "end_building_id", nullable = false)
	private Long endBuildingId;

	@Column(name = "response_json", nullable = false, columnDefinition = "MEDIUMTEXT")
	private String responseJson;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@Column(name = "expires_at", nullable = false)
	private LocalDateTime expiresAt;
}