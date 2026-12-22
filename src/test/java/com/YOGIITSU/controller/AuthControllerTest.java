package com.YOGIITSU.controller;

import com.YOGIITSU.dto.ResponseDto.TokenResponseDto;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.exception.auth.InvalidTokenException;
import com.YOGIITSU.exception.auth.MissingTokenException;
import com.YOGIITSU.jwt.CustomUserDetails;
import com.YOGIITSU.jwt.JwtTokenProvider;
import com.YOGIITSU.repository.MemberRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

	@InjectMocks
	private AuthController authController;

	@Mock
	private JwtTokenProvider jwtTokenProvider;

	@Mock
	private MemberRepository memberRepository;

	private Authentication expiredAuth(Long id, String role) {
		CustomUserDetails details = new CustomUserDetails(id, "user1", "테스터", "t@gmail.com", "",
			role, List.of(new SimpleGrantedAuthority(role)));
		return new UsernamePasswordAuthenticationToken(details, "", details.getAuthorities());
	}

	private Member member(Long id, String role) {
		return Member.builder().id(id).memberId("user1").userName("테스터").email("t@gmail.com")
			.password("encoded").role(role).joinAt(LocalDateTime.now()).build();
	}

	@Test
	@DisplayName("재발급_성공_현재_회원정보_기준으로_발급")
	void reissue_success() {
		when(jwtTokenProvider.getAuthenticationFromExpiredToken("oldAccess")).thenReturn(expiredAuth(1L, "ADMIN"));
		when(jwtTokenProvider.validateRefreshToken("validRefresh", 1L)).thenReturn(true);
		// DB에서는 권한이 USER로 변경된 상태
		when(memberRepository.findById(1L)).thenReturn(Optional.of(member(1L, "USER")));
		when(jwtTokenProvider.generateToken(any(Authentication.class))).thenReturn(
			TokenResponseDto.builder().accessToken("newAccess").refreshToken("newRefresh").build());

		ResponseEntity<Map<String, String>> response = authController.reissue("Bearer oldAccess", "validRefresh");

		assertEquals("토큰이 재발급되었습니다.", response.getBody().get("message"));
		assertEquals("Bearer newAccess", response.getHeaders().getFirst("Authorization"));
		assertEquals("newRefresh", response.getHeaders().getFirst("X-Refresh-Token"));

		ArgumentCaptor<Authentication> captor = ArgumentCaptor.forClass(Authentication.class);
		verify(jwtTokenProvider).generateToken(captor.capture());
		assertEquals("USER", ((CustomUserDetails) captor.getValue().getPrincipal()).getRole());
	}

	@Test
	@DisplayName("재발급_실패_토큰없음")
	void reissue_missing_token() {
		assertThrows(MissingTokenException.class, () -> authController.reissue(null, null));
	}

	@Test
	@DisplayName("재발급_실패_다른_회원의_리프레시토큰")
	void reissue_refresh_token_not_for_member() {
		when(jwtTokenProvider.getAuthenticationFromExpiredToken("oldAccess")).thenReturn(expiredAuth(1L, "USER"));
		when(jwtTokenProvider.validateRefreshToken("othersRefresh", 1L)).thenReturn(false);

		assertThrows(InvalidTokenException.class,
			() -> authController.reissue("Bearer oldAccess", "othersRefresh"));
		verify(jwtTokenProvider, never()).generateToken(any());
	}

	@Test
	@DisplayName("재발급_실패_탈퇴한_회원")
	void reissue_member_deleted() {
		when(jwtTokenProvider.getAuthenticationFromExpiredToken("oldAccess")).thenReturn(expiredAuth(1L, "USER"));
		when(jwtTokenProvider.validateRefreshToken("validRefresh", 1L)).thenReturn(true);
		when(memberRepository.findById(1L)).thenReturn(Optional.empty());

		assertThrows(InvalidTokenException.class,
			() -> authController.reissue("Bearer oldAccess", "validRefresh"));
		verify(jwtTokenProvider, never()).generateToken(any());
	}
}
