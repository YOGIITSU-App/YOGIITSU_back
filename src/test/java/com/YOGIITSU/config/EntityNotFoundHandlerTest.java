package com.YOGIITSU.config;

import com.YOGIITSU.config.handler.GlobalExceptionHandler;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EntityNotFoundHandlerTest {

	@RestController
	static class TestController {
		@GetMapping("/entity-not-found")
		public String entityNotFound() {
			throw new EntityNotFoundException("Unable to find Building with id 1");
		}
	}

	@Test
	@DisplayName("EntityNotFoundException은_회원_없음이_아닌_리소스_없음으로_응답")
	void entityNotFound_returnsResourceNotFound() throws Exception {
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
			.setControllerAdvice(new GlobalExceptionHandler())
			.build();

		mockMvc.perform(get("/entity-not-found"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("RESOURCE_008"))
			.andExpect(jsonPath("$.status").value(404));
	}
}
