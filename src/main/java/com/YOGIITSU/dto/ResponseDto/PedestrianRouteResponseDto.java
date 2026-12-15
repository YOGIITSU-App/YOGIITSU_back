package com.YOGIITSU.dto.ResponseDto;

import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class PedestrianRouteResponseDto {

	/** TMAP / CACHE / FALLBACK */
	private String source;

	/** 도보 소요 시간 (초) */
	private Integer travelTime;

	private List<Map<String, Object>> features;

	private Boolean snapped;

	private SnappedBuildingDto snappedBuilding;
}