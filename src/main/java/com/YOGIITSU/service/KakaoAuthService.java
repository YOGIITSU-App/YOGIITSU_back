package com.YOGIITSU.service;

import com.YOGIITSU.dto.ResponseDto.TokenResponseDto;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.jwt.CustomUserDetails;
import com.YOGIITSU.jwt.JwtTokenProvider;
import com.YOGIITSU.exception.validation.InvalidArgumentException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.YOGIITSU.exception.external.KakaoAuthException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;


import java.util.Map;
import org.springframework.web.reactive.function.client.WebClientResponseException;

@Service
@RequiredArgsConstructor
public class KakaoAuthService {

	private final UserService userService;

	private final JwtTokenProvider jwtTokenProvider;
	private final WebClient webClient = WebClient.create();
	private static final Logger logger = LoggerFactory.getLogger(KakaoAuthService.class);

	private static final String KAKAO_USER_INFO_URI = "https://kapi.kakao.com/v2/user/me";
	private static final String KAKAO_TOKEN_INFO_URI = "https://kapi.kakao.com/v1/user/access_token_info";

	// 요기있수 카카오 앱 ID. 설정되어 있으면 토큰이 이 앱에 대해 발급된 것인지 검증한다.
	@Value("${kakao.app-id:}")
	private String kakaoAppId;

	@Transactional
	public TokenResponseDto loginWithKakao(String accessToken) {
		try {
			// 0. 토큰이 요기있수 앱에 대해 발급된 것인지 확인
			verifyTokenIssuedForThisApp(accessToken);

			// 1. 카카오 서버로부터 사용자 정보 받아오기
			Map<String, Object> userInfo = getUserInfoFromKakao(accessToken);

			// 2. 받은 정보에서 이메일과 닉네임 추출
			Map<String, Object> kakaoAccount = (Map<String, Object>) userInfo.get("kakao_account");
			Map<String, Object> profile = (Map<String, Object>) kakaoAccount.get("profile");

			String email = (String) kakaoAccount.get("email");
			String nickname = (String) profile.get("nickname");

			// 이메일 제공에 동의하지 않았거나, 인증되지 않은 이메일은 계정 식별에 사용하지 않는다.
			if (email == null || email.isBlank()) {
				throw new KakaoAuthException("카카오 계정의 이메일 제공 동의가 필요합니다.");
			}
			if (!Boolean.TRUE.equals(kakaoAccount.get("is_email_valid"))
				|| !Boolean.TRUE.equals(kakaoAccount.get("is_email_verified"))) {
				throw new KakaoAuthException("카카오 계정의 이메일 인증이 필요합니다.");
			}

			// 3. UserService를 통해 사용자 조회 또는 신규 가입 처리
			Member member = userService.processOAuthUser("kakao", email, nickname);

			// 4. 자체 인증 토큰 생성을 위한 Authentication 객체 생성
			CustomUserDetails userDetails = new CustomUserDetails(
				member.getId(),
				member.getMemberId(),
				member.getUserName(),
				member.getEmail(),
				member.getPassword(),
				member.getRole(),
				member.getAuthorities()
			);
			Authentication authentication = new UsernamePasswordAuthenticationToken(
				userDetails, null, userDetails.getAuthorities()
			);

			// 5. 자체 JWT를 생성하여 반환
			return jwtTokenProvider.generateToken(authentication);

		} catch (WebClientResponseException e) {
			if (e.getStatusCode().is4xxClientError()) {
				// 만료되거나 잘못된 카카오 액세스 토큰: 사용자 입력 문제이므로 WARN
				logger.warn("카카오 API 요청 거절: 상태 코드 {}", e.getStatusCode());
			} else {
				logger.error("카카오 API 에러 발생! 상태 코드: {}", e.getStatusCode(), e);
			}
			if (logger.isDebugEnabled()) {
				logger.debug("카카오 API 응답 본문: {}", e.getResponseBodyAsString());
			}
			throw new InvalidArgumentException("카카오 서버로부터 사용자 정보를 가져오는 데 실패했습니다.");
		}
	}

	/**
	 * 카카오 서버로부터 사용자 정보를 가져오는 메소드
	 *
	 * @param accessToken 카카오 액세스 토큰
	 * @return 사용자 정보 맵
	 */
	Map<String, Object> getUserInfoFromKakao(String accessToken) {
		return webClient.post()
			.uri(KAKAO_USER_INFO_URI)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
			.contentType(MediaType.APPLICATION_FORM_URLENCODED)
			.retrieve()
			.bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {
			})
			.block();
	}

	/**
	 * 액세스 토큰이 요기있수 카카오 앱에 대해 발급된 것인지 확인한다.
	 * 다른 앱에서 발급된 토큰으로 로그인하는 것을 방지한다.
	 */
	private void verifyTokenIssuedForThisApp(String accessToken) {
		if (kakaoAppId == null || kakaoAppId.isBlank()) {
			logger.warn("kakao.app-id(KAKAO_APP_ID)가 설정되지 않아 카카오 토큰의 발급 앱 검증을 건너뜁니다.");
			return;
		}
		Map<String, Object> tokenInfo = getTokenInfoFromKakao(accessToken);
		Object appId = tokenInfo == null ? null : tokenInfo.get("app_id");
		if (appId == null || !kakaoAppId.trim().equals(String.valueOf(appId))) {
			logger.warn("카카오 토큰의 발급 앱이 일치하지 않습니다.");
			throw new KakaoAuthException("유효하지 않은 카카오 토큰입니다.");
		}
	}

	/**
	 * 카카오 서버로부터 액세스 토큰 정보를 가져오는 메소드 (app_id 포함)
	 */
	Map<String, Object> getTokenInfoFromKakao(String accessToken) {
		return webClient.get()
			.uri(KAKAO_TOKEN_INFO_URI)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
			.retrieve()
			.bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {
			})
			.block();
	}
}
