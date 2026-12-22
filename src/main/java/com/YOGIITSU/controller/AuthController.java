package com.YOGIITSU.controller;

import com.YOGIITSU.exception.auth.InvalidTokenException;
import com.YOGIITSU.exception.auth.MissingTokenException;
import com.YOGIITSU.dto.ResponseDto.TokenResponseDto;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.jwt.CustomUserDetails;
import com.YOGIITSU.jwt.JwtTokenProvider;
import com.YOGIITSU.repository.MemberRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Tag(name = "인증 관련 API", description = "토큰 재발급, 인증 관련 기능 제공")
@RestController
@RequiredArgsConstructor
@RequestMapping("/auth")
public class AuthController {

	private final JwtTokenProvider jwtTokenProvider;
	private final MemberRepository memberRepository;

	@Operation(
		summary = "토큰 재발급",
		description = """
			만료된 AccessToken과 유효한 RefreshToken을 이용하여 새 AccessToken과 RefreshToken을 재발급합니다.  
						
			Swagger 사용 시:
			- 위쪽 Authorize 버튼 클릭 → Bearer {AccessToken} 입력  
			- 아래 요청 파라미터는 **비워두세요**  
			- X-Refresh-Token은 Headers 항목에 직접 추가하세요  
						
			응답:
			- 새 AccessToken은 Authorization 헤더로 전달  
			- 새 RefreshToken은 X-Refresh-Token 헤더로 전달
			""",
		responses = {
			@ApiResponse(
				responseCode = "200",
				description = "토큰 재발급 성공",
				headers = {
					@Header(name = "Authorization", description = "Bearer {new AccessToken}"),
					@Header(name = "X-Refresh-Token", description = "{new RefreshToken}")
				}
			),
			@ApiResponse(responseCode = "400", description = "토큰 누락 또는 유효하지 않음")
		}
	)
	@PostMapping("/reissue")
	public ResponseEntity<Map<String, String>> reissue(
		@Parameter(hidden = true)
		@RequestHeader(value = "Authorization", required = false) String accessTokenHeader,

		@Parameter(description = "RefreshToken은 반드시 X-Refresh-Token 헤더에 넣어주세요. <br> 예시: eyJhbGciOiJIUzI1NiJ9...", required = true)
		@RequestHeader(value = "X-Refresh-Token", required = false) String refreshToken
	) {
		if (accessTokenHeader == null || refreshToken == null) {
			throw new MissingTokenException();
		}

		String accessToken = accessTokenHeader.replace("Bearer ", "");

		// 1. 만료된 AccessToken에서도 사용자 정보 추출 가능 (서명 검증 포함)
		Authentication expired = jwtTokenProvider.getAuthenticationFromExpiredToken(accessToken);
		Long memberId = ((CustomUserDetails) expired.getPrincipal()).getId();

		// 2. RefreshToken이 유효하고, 같은 회원에게 발급된 것인지 확인
		if (!jwtTokenProvider.validateRefreshToken(refreshToken, memberId)) {
			throw new InvalidTokenException();
		}

		// 3. 회원이 여전히 존재하는지 확인하고, 현재 회원 정보(권한 등) 기준으로 재발급
		Member member = memberRepository.findById(memberId)
			.orElseThrow(InvalidTokenException::new);
		CustomUserDetails userDetails = new CustomUserDetails(
			member.getId(), member.getMemberId(), member.getUserName(), member.getEmail(),
			"", member.getRole(), member.getAuthorities());
		Authentication authentication = new UsernamePasswordAuthenticationToken(
			userDetails, "", userDetails.getAuthorities());

		TokenResponseDto newTokens = jwtTokenProvider.generateToken(authentication);

		HttpHeaders headers = new HttpHeaders();
		headers.set("Authorization", "Bearer " + newTokens.getAccessToken());
		headers.set("X-Refresh-Token", newTokens.getRefreshToken());

		return ResponseEntity.ok()
			.headers(headers)
			.body(Map.of("message", "토큰이 재발급되었습니다."));
	}
}
