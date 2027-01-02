package com.YOGIITSU.service;

import com.YOGIITSU.support.LogCapture;
import java.io.IOException;
import java.security.GeneralSecurityException;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.jwt.JwtTokenProvider;
import com.YOGIITSU.dto.ResponseDto.TokenResponseDto;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken.Payload;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.YOGIITSU.exception.external.GoogleAuthException;
import org.springframework.security.core.Authentication;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GoogleAuthServiceTest {

	@Mock
	private GoogleIdTokenVerifier googleIdTokenVerifier;

	@Mock
	private UserService userService;

	@Mock
	private JwtTokenProvider jwtTokenProvider;

	@InjectMocks
	private GoogleAuthService googleAuthService;

	@DisplayName("구글 로그인 성공")
	@Test
	void verifyGoogleIdTokenAndLogin_success() throws Exception {
		// given
		String idTokenString = "valid-token";

		GoogleIdToken googleIdToken = mock(GoogleIdToken.class);
		Payload payload = mock(Payload.class);
		Member member = createDummyMember();

		TokenResponseDto expectedTokenResponse = TokenResponseDto.builder()
			.accessToken("access-token")
			.refreshToken("refresh-token")
			.build();

		when(googleIdTokenVerifier.verify(idTokenString)).thenReturn(googleIdToken);
		when(googleIdToken.getPayload()).thenReturn(payload);
		when(payload.getEmail()).thenReturn("test@gmail.com");
		when(payload.get("name")).thenReturn("테스트유저");

		when(userService.processOAuthUser("google", "test@gmail.com", "테스트유저"))
			.thenReturn(member);

		when(jwtTokenProvider.generateToken(any(Authentication.class)))
			.thenReturn(expectedTokenResponse);

		// when
		TokenResponseDto result =
			googleAuthService.verifyGoogleIdTokenAndLogin(idTokenString);

		// then
		assertNotNull(result);
		assertEquals(expectedTokenResponse, result);

		verify(googleIdTokenVerifier).verify(idTokenString);
		verify(userService).processOAuthUser("google", "test@gmail.com", "테스트유저");
		verify(jwtTokenProvider).generateToken(any(Authentication.class));
	}

	@DisplayName("구글 로그인 실패 - ID Token 검증 결과 null")
	@Test
	void verifyGoogleIdTokenAndLogin_fail_invalidToken() throws Exception {
		// given
		String idTokenString = "invalid-token";
		when(googleIdTokenVerifier.verify(idTokenString)).thenReturn(null);

		// when & then
		assertThrows(GoogleAuthException.class,
			() -> googleAuthService.verifyGoogleIdTokenAndLogin(idTokenString));

		verify(googleIdTokenVerifier).verify(idTokenString);
		verify(userService, never()).processOAuthUser(any(), any(), any());
		verify(jwtTokenProvider, never()).generateToken(any());
	}

	@DisplayName("구글 로그인 실패 - 토큰 검증 중 예외 발생")
	@Test
	void verifyGoogleIdTokenAndLogin_fail_verifierException() throws Exception {
		// given
		String idTokenString = "error-token";
		when(googleIdTokenVerifier.verify(idTokenString))
			.thenThrow(new RuntimeException("Google verify error"));

		// when & then
		assertThrows(GoogleAuthException.class,
			() -> googleAuthService.verifyGoogleIdTokenAndLogin(idTokenString));

		verify(googleIdTokenVerifier).verify(idTokenString);
		verify(userService, never()).processOAuthUser(any(), any(), any());
		verify(jwtTokenProvider, never()).generateToken(any());
	}

	private Member createDummyMember() {
		return Member.builder()
			.id(1L)
			.memberId("google_123")
			.userName("테스트유저")
			.email("test@gmail.com")
			.password("oauth")
			.role("ROLE_USER")
			.build();
	}

	@DisplayName("구글 로그인 실패 - 유효하지 않은 토큰은 WARN만 남김")
	@Test
	void invalidToken_logsWarnOnly() throws Exception {
		when(googleIdTokenVerifier.verify("bad-token")).thenReturn(null);

		try (LogCapture logs = LogCapture.of(GoogleAuthService.class)) {
			assertThrows(GoogleAuthException.class, () -> googleAuthService.verifyGoogleIdTokenAndLogin("bad-token"));
			assertTrue(logs.hasWarn());
			assertFalse(logs.hasError());
		}
	}

	@DisplayName("구글 로그인 실패 - 서명 오류는 WARN만 남김")
	@Test
	void badSignature_logsWarnOnly() throws Exception {
		when(googleIdTokenVerifier.verify("forged")).thenThrow(new GeneralSecurityException("bad signature"));

		try (LogCapture logs = LogCapture.of(GoogleAuthService.class)) {
			assertThrows(GoogleAuthException.class, () -> googleAuthService.verifyGoogleIdTokenAndLogin("forged"));
			assertFalse(logs.hasError());
		}
	}

	@DisplayName("구글 로그인 실패 - 공개키 조회 실패(네트워크)는 ERROR로 남기고 응답은 그대로")
	@Test
	void certFetchFailure_logsError() throws Exception {
		when(googleIdTokenVerifier.verify("token")).thenThrow(new IOException("connect timed out"));

		try (LogCapture logs = LogCapture.of(GoogleAuthService.class)) {
			assertThrows(GoogleAuthException.class, () -> googleAuthService.verifyGoogleIdTokenAndLogin("token"));
			assertTrue(logs.hasError());
		}
	}

	@DisplayName("구글 로그인 실패 - 토큰 검증 이후 회원 처리 오류는 ERROR로 남김")
	@Test
	void failureAfterVerification_logsError() throws Exception {
		GoogleIdToken googleIdToken = mock(GoogleIdToken.class);
		Payload payload = mock(Payload.class);
		when(googleIdTokenVerifier.verify("token")).thenReturn(googleIdToken);
		when(googleIdToken.getPayload()).thenReturn(payload);
		when(payload.getEmail()).thenReturn("test@gmail.com");
		when(payload.get("name")).thenReturn("테스트유저");
		when(userService.processOAuthUser("google", "test@gmail.com", "테스트유저"))
			.thenThrow(new IllegalStateException("db down"));

		try (LogCapture logs = LogCapture.of(GoogleAuthService.class)) {
			assertThrows(GoogleAuthException.class, () -> googleAuthService.verifyGoogleIdTokenAndLogin("token"));
			assertTrue(logs.hasError());
		}
	}
}
