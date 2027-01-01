package com.YOGIITSU.controller;

import com.YOGIITSU.config.handler.GlobalExceptionHandler;
import com.YOGIITSU.dto.ResponseDto.PedestrianRouteResponseDto;
import com.YOGIITSU.exception.auth.TooManyRequestsException;
import com.YOGIITSU.service.TmapRouteService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
	controllers = RouteController.class,
	excludeAutoConfiguration = {
		SecurityAutoConfiguration.class,
		UserDetailsServiceAutoConfiguration.class,
		OAuth2ClientAutoConfiguration.class,
		OAuth2ClientWebSecurityAutoConfiguration.class,
		OAuth2ResourceServerAutoConfiguration.class
	}
)
@Import(GlobalExceptionHandler.class)
class RouteControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TmapRouteService tmapRouteService;

	@DisplayName("경로조회_성공")
	@Test
	void 경로조회_성공() throws Exception {
		PedestrianRouteResponseDto response = PedestrianRouteResponseDto.builder()
			.source("TMAP").travelTime(120).features(List.of()).snapped(false).build();
		// MockMvc 기본 remoteAddr는 127.0.0.1(루프백) → IpExtractor가 null 반환하므로 any() 사용
		when(tmapRouteService.getRoute(any(), any())).thenReturn(response);

		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startBuildingId": 1, "endBuildingId": 2}
					"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.source").value("TMAP"))
			.andExpect(jsonPath("$.travelTime").value(120));
	}

	@DisplayName("경로조회_실패_도착건물ID없음")
	@Test
	void 경로조회_실패_도착건물ID없음() throws Exception {
		// @NotNull(endBuildingId) 위반 → 400
		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startBuildingId": 1}
					"""))
			.andExpect(status().isBadRequest());
	}

	@DisplayName("경로조회_실패_현재위치출발좌표없음")
	@Test
	void 경로조회_실패_현재위치출발좌표없음() throws Exception {
		// startBuildingId == null이면 위도·경도 필수 (@AssertTrue isCurrentLocationValid) → 400
		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"endBuildingId": 2}
					"""))
			.andExpect(status().isBadRequest());
	}

	@DisplayName("경로조회_실패_위도범위초과")
	@Test
	void 경로조회_실패_위도범위초과() throws Exception {
		// @DecimalMax("90.0") 위반: startLatitude = 91.0 → 400
		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"endBuildingId": 2, "startLatitude": 91.0, "startLongitude": 127.0}
					"""))
			.andExpect(status().isBadRequest());
	}

	@DisplayName("경로조회_공인IP_추출후_서비스_전달")
	@Test
	void 경로조회_IP추출_서비스_전달() throws Exception {
		PedestrianRouteResponseDto response = PedestrianRouteResponseDto.builder()
			.source("TMAP").travelTime(120).features(List.of()).snapped(false).build();
		when(tmapRouteService.getRoute(any(), anyString())).thenReturn(response);

		mockMvc.perform(post("/route/pedestrian")
				.with(req -> { req.setRemoteAddr("1.2.3.4"); return req; })
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startBuildingId": 1, "endBuildingId": 2}
					"""))
			.andExpect(status().isOk());

		ArgumentCaptor<String> ipCaptor = ArgumentCaptor.forClass(String.class);
		verify(tmapRouteService).getRoute(any(), ipCaptor.capture());
		assertThat(ipCaptor.getValue()).isEqualTo("1.2.3.4");
	}

	@DisplayName("경로조회_사설IP_식별불가_null_전달")
	@Test
	void 경로조회_사설IP_식별불가_null_전달() throws Exception {
		PedestrianRouteResponseDto response = PedestrianRouteResponseDto.builder()
			.source("FALLBACK").travelTime(120).features(List.of()).snapped(false).build();
		when(tmapRouteService.getRoute(any(), any())).thenReturn(response);

		mockMvc.perform(post("/route/pedestrian")
				.with(req -> { req.setRemoteAddr("127.0.0.1"); return req; }) // X-Real-IP 없음
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startBuildingId": 1, "endBuildingId": 2}
					"""))
			.andExpect(status().isOk());

		ArgumentCaptor<String> ipCaptor = ArgumentCaptor.forClass(String.class);
		verify(tmapRouteService).getRoute(any(), ipCaptor.capture());
		assertThat(ipCaptor.getValue()).isNull();
	}

	@DisplayName("건물→현재위치_요청_200")
	@Test
	void 건물_현재위치_요청_200() throws Exception {
		PedestrianRouteResponseDto response = PedestrianRouteResponseDto.builder()
			.source("TMAP").travelTime(120).features(List.of()).snapped(false).build();
		when(tmapRouteService.getRoute(any(), any())).thenReturn(response);

		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startBuildingId": 1, "endLatitude": 37.05, "endLongitude": 127.05}
					"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.source").value("TMAP"));
	}

	@DisplayName("건물→현재위치_도착정보없음_400")
	@Test
	void 건물_현재위치_도착정보없음_400() throws Exception {
		// startBuildingId만 있고 endBuildingId·endLatitude·endLongitude 모두 없음 → isEndLocationValid 위반 → 400
		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startBuildingId": 1}
					"""))
			.andExpect(status().isBadRequest());
	}

	@DisplayName("건물→현재위치_도착좌표하나만_400")
	@Test
	void 건물_현재위치_도착좌표하나만_400() throws Exception {
		// endLatitude만 있고 endLongitude 없음 → isEndLocationValid 위반 → 400
		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startBuildingId": 1, "endLatitude": 37.05}
					"""))
			.andExpect(status().isBadRequest());
	}

	@DisplayName("건물→현재위치_도착위도범위초과_400")
	@Test
	void 건물_현재위치_도착위도범위초과_400() throws Exception {
		// @DecimalMax("90.0") 위반: endLatitude = 91.0 → 400
		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startBuildingId": 1, "endLatitude": 91.0, "endLongitude": 127.05}
					"""))
			.andExpect(status().isBadRequest());
	}

	@DisplayName("출발도착모두좌표_400")
	@Test
	void 출발도착모두좌표_400() throws Exception {
		// startBuildingId·endBuildingId 모두 없음 → isAtLeastOneBuildingProvided 위반 → 400
		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"startLatitude": 37.05, "startLongitude": 127.05, "endLatitude": 37.06, "endLongitude": 127.06}
					"""))
			.andExpect(status().isBadRequest());
	}

	@DisplayName("경로조회_IP제한_초과_429반환")
	@Test
	void 경로조회_IP제한_초과_429반환() throws Exception {
		when(tmapRouteService.getRoute(any(), any()))
			.thenThrow(new TooManyRequestsException("길찾기 요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."));

		mockMvc.perform(post("/route/pedestrian")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"endBuildingId": 2, "startLatitude": 37.05, "startLongitude": 127.05}
					"""))
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.detail").value("길찾기 요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."));
	}
}
