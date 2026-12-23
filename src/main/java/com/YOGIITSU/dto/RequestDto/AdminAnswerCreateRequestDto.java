package com.YOGIITSU.dto.RequestDto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class AdminAnswerCreateRequestDto {

    @NotBlank(message = "답변 제목을 입력해주세요.")
    @Size(max = 255, message = "답변 제목은 255자 이내로 입력해주세요.")
    private String answerTitle;

    @NotBlank(message = "답변 내용을 입력해주세요.")
    @Size(max = 5000, message = "답변 내용은 5000자 이내로 입력해주세요.")
    private String answerContent;
}
