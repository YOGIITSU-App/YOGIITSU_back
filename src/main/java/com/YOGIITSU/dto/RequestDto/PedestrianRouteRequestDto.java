package com.YOGIITSU.dto.RequestDto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class PedestrianRouteRequestDto {

	/** null이면 현재위치 출발 — 이때 좌표 필드 필수 */
	private Long startBuildingId;

	@DecimalMin(value = "-90.0", message = "위도는 -90 이상이어야 합니다.")
	@DecimalMax(value = "90.0", message = "위도는 90 이하여야 합니다.")
	private Double startLatitude;

	@DecimalMin(value = "-180.0", message = "경도는 -180 이상이어야 합니다.")
	@DecimalMax(value = "180.0", message = "경도는 180 이하여야 합니다.")
	private Double startLongitude;

	private Long endBuildingId;

	@DecimalMin(value = "-90.0", message = "위도는 -90 이상이어야 합니다.")
	@DecimalMax(value = "90.0", message = "위도는 90 이하여야 합니다.")
	private Double endLatitude;

	@DecimalMin(value = "-180.0", message = "경도는 -180 이상이어야 합니다.")
	@DecimalMax(value = "180.0", message = "경도는 180 이하여야 합니다.")
	private Double endLongitude;

	@AssertTrue(message = "현재위치 출발 시 위도·경도는 필수입니다.")
	public boolean isCurrentLocationValid() {
		if (startBuildingId == null) {
			return startLatitude != null && startLongitude != null;
		}
		return true;
	}

	@AssertTrue(message = "도착 건물 ID가 없으면 도착 위도·경도는 필수입니다.")
	public boolean isEndLocationValid() {
		if (endBuildingId == null) {
			return endLatitude != null && endLongitude != null;
		}
		return true;
	}

	@AssertTrue(message = "출발과 도착 중 하나 이상은 건물 ID가 필요합니다.")
	public boolean isAtLeastOneBuildingProvided() {
		return startBuildingId != null || endBuildingId != null;
	}
}