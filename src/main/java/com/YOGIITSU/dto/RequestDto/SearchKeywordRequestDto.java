package com.YOGIITSU.dto.RequestDto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@AllArgsConstructor
@NoArgsConstructor

public class SearchKeywordRequestDto {

	@NotBlank(message = "검색어를 입력해주세요.")
	@Size(max = 100, message = "검색어는 100자 이내로 입력해주세요.")
	private String keyword;
}
