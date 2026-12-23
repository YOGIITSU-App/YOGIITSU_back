package com.YOGIITSU.dto.RequestDto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 문의 등록 요청 DTO
 * - 사용자가 작성한 제목, 내용을 전달 받음
 */
@Getter
@AllArgsConstructor
public class InquiryRequestDto {

    /** 문의 등록 시에만 적용하는 검증 그룹 (수정은 제목/내용 중 하나만 보내도 됨) */
    public interface OnCreate {
    }

    public static final int TITLE_MAX_LENGTH = 255;
    public static final int CONTENT_MAX_LENGTH = 5000;

    @NotBlank(message = "문의 제목을 입력해주세요.", groups = OnCreate.class)
    @Size(max = TITLE_MAX_LENGTH, message = "문의 제목은 255자 이내로 입력해주세요.")
    private String inquiryTitle;  // 문의 제목

    @NotBlank(message = "문의 내용을 입력해주세요.", groups = OnCreate.class)
    @Size(max = CONTENT_MAX_LENGTH, message = "문의 내용은 5000자 이내로 입력해주세요.")
    private String inquiryContent;  // 문의 내용

}
