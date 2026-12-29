package com.YOGIITSU.config;

import com.YOGIITSU.config.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

	private MockMvc mockMvc;

	@RestController
	static class TestController {
		@GetMapping("/test")
		public String get() {
			return "ok";
		}

		@GetMapping("/header")
		public String header(@org.springframework.web.bind.annotation.RequestHeader("X-Required") String value) {
			return value;
		}

		@GetMapping("/param")
		public String param(@org.springframework.web.bind.annotation.RequestParam("q") String q) {
			return q;
		}

		@GetMapping("/duplicate")
		public String duplicate() {
			throw new org.springframework.dao.DataIntegrityViolationException(
				"could not execute statement", new java.sql.SQLIntegrityConstraintViolationException(
				"Duplicate entry 'secret-value' for key 'uk_test'"));
		}
	}

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
			.setControllerAdvice(new GlobalExceptionHandler())
			.build();
	}

	@Test
	@DisplayName("DB_제약_위반시_409_응답_및_상세_미노출")
	void dataIntegrityViolation_returns409() throws Exception {
		mockMvc.perform(get("/duplicate"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("RESOURCE_010"))
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(content().string(org.hamcrest.Matchers.not(
				org.hamcrest.Matchers.containsString("secret-value"))));
	}

	@Test
	@DisplayName("존재하지_않는_경로_요청시_404_응답")
	void noHandlerFound_returns404() throws Exception {
		mockMvc.perform(get("/nonexistent-path"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("RESOURCE_008"))
			.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	@DisplayName("지원하지_않는_메서드_요청시_405_응답")
	void methodNotSupported_returns405() throws Exception {
		mockMvc.perform(delete("/test"))
			.andExpect(status().isMethodNotAllowed())
			.andExpect(header().string("Allow", "GET"))
			.andExpect(jsonPath("$.code").value("VALIDATION_009"))
			.andExpect(jsonPath("$.status").value(405));
	}

	@Test
	@DisplayName("필수_요청_헤더_누락시_400_응답")
	void missingRequestHeader_returns400() throws Exception {
		mockMvc.perform(get("/header"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.detail").value("필수 요청 값이 누락되었습니다."));
	}

	@Test
	@DisplayName("필수_요청_헤더가_있으면_정상_응답")
	void requestHeaderPresent_returns200() throws Exception {
		mockMvc.perform(get("/header").header("X-Required", "v"))
			.andExpect(status().isOk());
	}

	@Test
	@DisplayName("필수_요청_파라미터_누락시_기존과_같이_400_응답")
	void missingRequestParam_returns400() throws Exception {
		mockMvc.perform(get("/param"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("요청 파라미터가 올바르지 않습니다."));
	}
}
