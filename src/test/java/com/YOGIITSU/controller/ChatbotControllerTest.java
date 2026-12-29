package com.YOGIITSU.controller;

import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto;
import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto.Action;
import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto.Option;
import com.YOGIITSU.exception.validation.InvalidArgumentException;
import com.YOGIITSU.service.ChatbotService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
	controllers = ChatbotController.class,
	excludeAutoConfiguration = {
		SecurityAutoConfiguration.class,
		UserDetailsServiceAutoConfiguration.class,
		OAuth2ClientAutoConfiguration.class,
		OAuth2ClientWebSecurityAutoConfiguration.class,
		OAuth2ResourceServerAutoConfiguration.class
	}
)
class ChatbotControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ChatbotService chatbotService;

	@Test
	@DisplayName("챗봇_노드_조회_응답_형식")
	void getNode_success() throws Exception {
		when(chatbotService.getNode("dept:2")).thenReturn(new ChatbotNodeResponseDto(
			"dept:2", "college:2", "국어국문학과",
			List.of(new Option("root", "처음으로")),
			List.of(Action.openBuilding(1L), Action.call("031-220-2502"))));

		mockMvc.perform(get("/chatbot/nodes/{nodeId}", "dept:2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nodeId").value("dept:2"))
			.andExpect(jsonPath("$.parentId").value("college:2"))
			.andExpect(jsonPath("$.message").value("국어국문학과"))
			.andExpect(jsonPath("$.options[0].nodeId").value("root"))
			.andExpect(jsonPath("$.options[0].label").value("처음으로"))
			.andExpect(jsonPath("$.actions", hasSize(2)))
			.andExpect(jsonPath("$.actions[0].type").value("OPEN_BUILDING"))
			.andExpect(jsonPath("$.actions[0].targetId").value(1))
			.andExpect(jsonPath("$.actions[0].value").doesNotExist())
			.andExpect(jsonPath("$.actions[1].type").value("CALL"))
			.andExpect(jsonPath("$.actions[1].value").value("031-220-2502"));
	}

	@Test
	@DisplayName("처음_화면은_parentId가_null로_포함")
	void getNode_rootHasNullParent() throws Exception {
		when(chatbotService.getNode("root")).thenReturn(new ChatbotNodeResponseDto(
			"root", null, "안녕하세요!", List.of(), List.of()));

		mockMvc.perform(get("/chatbot/nodes/{nodeId}", "root"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.parentId").value(nullValue()))
			.andExpect(jsonPath("$.options", hasSize(0)))
			.andExpect(jsonPath("$.actions", hasSize(0)));
	}

	@Test
	@DisplayName("알_수_없는_노드는_400")
	void getNode_invalid() throws Exception {
		when(chatbotService.getNode("nope")).thenThrow(new InvalidArgumentException("알 수 없는 챗봇 메뉴입니다."));

		mockMvc.perform(get("/chatbot/nodes/{nodeId}", "nope"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_002"));
	}
}
