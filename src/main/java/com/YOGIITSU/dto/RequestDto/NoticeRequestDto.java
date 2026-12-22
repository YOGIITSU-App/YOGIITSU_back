package com.YOGIITSU.dto.RequestDto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class NoticeRequestDto {

    @NotBlank(message = "공지 제목은 필수입니다.")
    @Size(max = 255, message = "공지 제목은 255자 이내로 입력해주세요.")
    private String title;

    @NotBlank(message = "공지 내용은 필수입니다.")
    @Size(max = 5000, message = "공지 내용은 5000자 이내로 입력해주세요.")
    private String content;
}
