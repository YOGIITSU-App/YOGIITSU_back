package com.YOGIITSU.controller;

import com.YOGIITSU.dto.RequestDto.PedestrianRouteRequestDto;
import com.YOGIITSU.dto.ResponseDto.PedestrianRouteResponseDto;
import com.YOGIITSU.security.IpExtractor;
import com.YOGIITSU.service.TmapRouteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "경로 API", description = "보행자 경로 조회 API 제공")
@RestController
@RequiredArgsConstructor
@RequestMapping("/route")
public class RouteController {

	private final TmapRouteService tmapRouteService;

	@Operation(summary = "보행자 경로 조회")
	@PostMapping("/pedestrian")
	public ResponseEntity<PedestrianRouteResponseDto> getPedestrianRoute(
		@Valid @RequestBody PedestrianRouteRequestDto request,
		HttpServletRequest httpRequest) {
		String clientIp = IpExtractor.extract(httpRequest).orElse(null);
		return ResponseEntity.ok(tmapRouteService.getRoute(request, clientIp));
	}
}
