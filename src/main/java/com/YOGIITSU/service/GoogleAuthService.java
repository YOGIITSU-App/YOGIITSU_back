package com.YOGIITSU.service;

import com.YOGIITSU.entity.Member;
import com.YOGIITSU.jwt.CustomUserDetails;
import com.YOGIITSU.jwt.JwtTokenProvider;
import com.YOGIITSU.exception.external.GoogleAuthException;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken.Payload;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.io.IOException;
import java.security.GeneralSecurityException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.YOGIITSU.dto.ResponseDto.TokenResponseDto;

@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class GoogleAuthService {

	private final GoogleIdTokenVerifier googleIdTokenVerifier; // 1번에서 Bean으로 등록한 검증 객체
	private final UserService userService; // 2번에서 만든 사용자 처리 서비스
	private final JwtTokenProvider jwtTokenProvider; // 기존의 JWT 발급 Provider

	@Transactional
	public TokenResponseDto verifyGoogleIdTokenAndLogin(String idTokenString) {
		// 1. 구글 ID 토큰 검증
		// 잘못된 토큰(사용자 입력 문제)은 WARN, 인증서 조회 실패나 그 밖의 서버 오류는 ERROR로 남긴다.
		// 응답은 기존과 같이 GoogleAuthException(401)으로 통일한다.
		GoogleIdToken idToken;
		try {
			idToken = googleIdTokenVerifier.verify(idTokenString);
		} catch (IOException e) {
			log.error("Google 공개키 조회 실패 (Google 서버 또는 네트워크 문제)", e);
			throw new GoogleAuthException("Google ID Token 검증에 실패했습니다.", e);
		} catch (GeneralSecurityException | IllegalArgumentException e) {
			log.warn("Google ID Token 형식 또는 서명이 올바르지 않음: {}", e.getMessage());
			throw new GoogleAuthException("Google ID Token 검증에 실패했습니다.", e);
		} catch (RuntimeException e) {
			log.error("Google ID Token 검증 중 예상하지 못한 오류", e);
			throw new GoogleAuthException("Google ID Token 검증에 실패했습니다.", e);
		}
		if (idToken == null) {
			log.warn("Google ID Token 검증 실패: 유효하지 않거나 만료된 토큰");
			throw new GoogleAuthException("Google ID Token 검증에 실패했습니다.");
		}

		try {
			Payload payload = idToken.getPayload();

			// 2. 토큰에서 사용자 정보 추출
			String email = payload.getEmail();
			String name = (String) payload.get("name");

			// 3. UserService를 통해 사용자 조회 또는 신규 가입 처리
			Member member = userService.processOAuthUser("google", email, name);

			// 4. 우리 서비스의 인증 토큰 생성을 위한 Authentication 객체 생성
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

			return jwtTokenProvider.generateToken(authentication);

		} catch (RuntimeException e) {
			// 토큰은 유효했지만 회원 처리나 토큰 발급 중 실패한 경우: 서버 문제이므로 ERROR
			log.error("Google 로그인 처리 중 오류 (토큰 검증 이후)", e);
			throw new GoogleAuthException("Google ID Token 검증에 실패했습니다.", e);
		}
	}
}
