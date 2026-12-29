package com.YOGIITSU.controller;

import com.YOGIITSU.dto.ErrorResponse;
import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto;
import com.YOGIITSU.service.ChatbotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "챗봇 API", description = "선택지를 고르는 방식으로 학식, 편의시설, 학과, 셔틀, 공지, 앱 이용 방법을 안내합니다.")
@RestController
@RequestMapping("/chatbot")
@RequiredArgsConstructor
public class ChatbotController {

	private final ChatbotService chatbotService;

	@Operation(
		summary = "챗봇 노드 조회",
		description = """
			선택형 챗봇의 한 단계를 조회합니다. 로그인 없이 사용할 수 있습니다.
			- 처음에는 `root`를 조회합니다.
			- 이후에는 응답의 `options[].nodeId`를 그대로 다시 조회합니다. (ID 형식을 해석할 필요 없음)
			- `actions`는 앱 화면으로 이동하는 버튼입니다.
			""")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "성공 (대상이 삭제된 경우에도 안내 문구와 함께 200)"),
		@ApiResponse(responseCode = "400", description = "알 수 없는 노드 ID",
			content = @Content(mediaType = "application/json",
				schema = @Schema(implementation = ErrorResponse.class)))
	})
	@GetMapping("/nodes/{nodeId}")
	public ResponseEntity<ChatbotNodeResponseDto> getNode(
		@Parameter(description = "노드 ID", required = true, example = "root")
		@PathVariable String nodeId
	) {
		return ResponseEntity.ok(chatbotService.getNode(nodeId));
	}
}
