package com.YOGIITSU.dto.ResponseDto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 선택형 챗봇의 한 단계(노드) 응답
 * 앱은 message를 말풍선으로, options를 선택지 버튼으로, actions를 화면 이동 버튼으로 표시한다.
 */
@Schema(description = "챗봇 노드 응답")
public record ChatbotNodeResponseDto(
	@Schema(description = "현재 노드 ID", example = "dept:2")
	String nodeId,
	@Schema(description = "이전 단계 노드 ID (처음 화면은 null)", example = "college:2")
	@JsonInclude(JsonInclude.Include.ALWAYS)
	String parentId,
	@Schema(description = "챗봇 말풍선에 표시할 문장 (줄바꿈 포함)")
	String message,
	@Schema(description = "사용자가 고를 선택지. 선택 시 해당 nodeId를 다시 조회한다.")
	List<Option> options,
	@Schema(description = "앱 화면 이동 등 부가 버튼")
	List<Action> actions
) {

	public ChatbotNodeResponseDto {
		options = options == null ? List.of() : List.copyOf(options);
		actions = actions == null ? List.of() : List.copyOf(actions);
	}

	@Schema(description = "챗봇 선택지")
	public record Option(
		@Schema(description = "선택 시 조회할 노드 ID", example = "cafeteria:5")
		String nodeId,
		@Schema(description = "버튼에 표시할 문구", example = "🍚 오늘의 학식")
		String label
	) {
	}

	@Schema(description = "챗봇 부가 버튼")
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Action(
		@Schema(description = "동작 종류")
		ActionType type,
		@Schema(description = "버튼에 표시할 문구", example = "건물 상세 보기")
		String label,
		@Schema(description = "대상 ID (OPEN_BUILDING: 건물 ID, OPEN_NOTICE: 공지 ID)")
		Long targetId,
		@Schema(description = "부가 값 (OPEN_SCREEN: 화면 이름, CALL: 전화번호)")
		String value
	) {
		public static Action openBuilding(Long buildingId) {
			return new Action(ActionType.OPEN_BUILDING, "건물 상세 보기", buildingId, null);
		}

		public static Action openNotice(Long noticeId) {
			return new Action(ActionType.OPEN_NOTICE, "공지 전체 보기", noticeId, null);
		}

		public static Action openScreen(Screen screen, String label) {
			return new Action(ActionType.OPEN_SCREEN, label, null, screen.name());
		}

		public static Action call(String phone) {
			return new Action(ActionType.CALL, "전화 걸기", null, phone);
		}
	}

	public enum ActionType {
		OPEN_BUILDING,
		OPEN_NOTICE,
		OPEN_SCREEN,
		CALL
	}

	/** OPEN_SCREEN 동작으로 이동할 수 있는 앱 화면 */
	public enum Screen {
		MEAL,
		SHUTTLE,
		NOTICE_LIST,
		INQUIRY,
		MYPAGE
	}
}
