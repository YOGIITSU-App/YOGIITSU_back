package com.YOGIITSU.dto.ResponseDto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SnappedBuildingDto {

	private Long id;
	private String name;
	private Double latitude;
	private Double longitude;
}