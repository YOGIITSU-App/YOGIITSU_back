package com.YOGIITSU.controller;

import com.YOGIITSU.config.handler.GlobalExceptionHandler;
import com.YOGIITSU.dto.ResponseDto.PedestrianRouteResponseDto;
import com.YOGIITSU.service.TmapRouteService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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

import static org.mockito.ArgumentMatchers.any;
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
		when(tmapRouteService.getRoute(any())).thenReturn(response);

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
}
