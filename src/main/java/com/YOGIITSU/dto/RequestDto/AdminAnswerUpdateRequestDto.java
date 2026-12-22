package com.YOGIITSU.dto.RequestDto;

import jakarta.validation.constraints.Size;
import lombok.Getter;

/**
 * 관리자 답변 수정용 DTO
 * - 제목 또는 내용 중 하나 이상 입력
 * - 필수값 검사는 서비스 단에서 수동 처리, 길이만 DTO에서 검증
 */
@Getter
public class AdminAnswerUpdateRequestDto {

    @Size(max = 255, message = "답변 제목은 255자 이내로 입력해주세요.")
    private String answerTitle;

    @Size(max = 5000, message = "답변 내용은 5000자 이내로 입력해주세요.")
    private String answerContent;

}
