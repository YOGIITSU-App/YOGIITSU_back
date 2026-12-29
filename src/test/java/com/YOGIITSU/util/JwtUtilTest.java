package com.YOGIITSU.util;

import com.YOGIITSU.dto.ResponseDto.TokenResponseDto;
import com.YOGIITSU.exception.auth.InvalidTokenException;
import com.YOGIITSU.exception.auth.MissingTokenException;
import com.YOGIITSU.jwt.CustomUserDetails;
import com.YOGIITSU.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 요청 헤더의 토큰에서 회원 식별자를 꺼내는 JwtUtil 검증 (실제 JwtTokenProvider로 토큰을 발급해 사용)
 */
class JwtUtilTest {

	private static final String SECRET_KEY = "dGVzdFNlY3JldEtleUZvckpXVFRva2VuUHJvdmlkZXJUZXN0aW5nUHVycG9zZXM=";
	private static final String OTHER_SECRET_KEY = "b3RoZXJTZWNyZXRLZXlGb3JKV1RUb2tlblByb3ZpZGVyVGVzdGluZ1B1cnBvc2U=";

	private JwtTokenProvider jwtTokenProvider;
	private JwtUtil jwtUtil;

	@BeforeEach
	void setUp() {
		jwtTokenProvider = provider(SECRET_KEY, 3_600_000L);
		jwtUtil = new JwtUtil(jwtTokenProvider);
	}

	private static JwtTokenProvider provider(String secret, long accessTokenExpiry) {
		JwtTokenProvider provider = new JwtTokenProvider(secret);
		ReflectionTestUtils.setField(provider, "accessTokenExpiry", accessTokenExpiry);
		ReflectionTestUtils.setField(provider, "refreshTokenExpiry", 1_209_600_000L);
		return provider;
	}

	private static TokenResponseDto issue(JwtTokenProvider provider) {
		List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_USER"));
		CustomUserDetails user = new CustomUserDetails(
			15L, "tester01", "테스터", "tester@example.com", "", "USER", authorities);
		return provider.generateToken(new UsernamePasswordAuthenticationToken(user, "", authorities));
	}

	private static MockHttpServletRequest requestWith(String authorizationHeader) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		if (authorizationHeader != null) {
			request.addHeader("Authorization", authorizationHeader);
		}
		return request;
	}

	private MockHttpServletRequest validRequest() {
		return requestWith("Bearer " + issue(jwtTokenProvider).getAccessToken());
	}

	private MockHttpServletRequest expiredRequest() {
		// 만료 시간을 과거로 두어 이미 만료된 액세스 토큰을 발급한다
		return requestWith("Bearer " + issue(provider(SECRET_KEY, -60_000L)).getAccessToken());
	}

	private MockHttpServletRequest forgedRequest() {
		// 다른 키로 서명한 토큰
		return requestWith("Bearer " + issue(provider(OTHER_SECRET_KEY, 3_600_000L)).getAccessToken());
	}

	@Test
	@DisplayName("유효한_액세스토큰이면_회원_ID를_반환")
	void extractMemberId_validToken() {
		assertThat(jwtUtil.extractMemberId(validRequest())).isEqualTo(15L);
	}

	@Test
	@DisplayName("토큰이_없으면_MissingTokenException")
	void extractMemberId_missingToken() {
		assertThatThrownBy(() -> jwtUtil.extractMemberId(requestWith(null)))
			.isInstanceOf(MissingTokenException.class);
	}

	@Test
	@DisplayName("Bearer_형식이_아닌_헤더는_토큰_없음으로_처리")
	void extractMemberId_nonBearerHeader() {
		String token = issue(jwtTokenProvider).getAccessToken();

		assertThatThrownBy(() -> jwtUtil.extractMemberId(requestWith(token)))
			.isInstanceOf(MissingTokenException.class);
	}

	@Test
	@DisplayName("만료된_토큰이면_InvalidTokenException")
	void extractMemberId_expiredToken() {
		assertThatThrownBy(() -> jwtUtil.extractMemberId(expiredRequest()))
			.isInstanceOf(InvalidTokenException.class);
	}

	@Test
	@DisplayName("다른_키로_서명된_토큰이면_InvalidTokenException")
	void extractMemberId_forgedToken() {
		assertThatThrownBy(() -> jwtUtil.extractMemberId(forgedRequest()))
			.isInstanceOf(InvalidTokenException.class);
	}

	@Test
	@DisplayName("리프레시토큰으로는_회원_ID를_꺼낼_수_없음")
	void extractMemberId_refreshTokenRejected() {
		MockHttpServletRequest request = requestWith("Bearer " + issue(jwtTokenProvider).getRefreshToken());

		assertThatThrownBy(() -> jwtUtil.extractMemberId(request))
			.isInstanceOf(InvalidTokenException.class);
		assertThat(jwtUtil.extractMemberIdSafely(request)).isNull();
		assertThat(jwtUtil.extractMemberIdStringSafely(request)).isNull();
	}

	@Test
	@DisplayName("Safely_유효한_토큰이면_회원_ID를_반환")
	void extractMemberIdSafely_validToken() {
		assertThat(jwtUtil.extractMemberIdSafely(validRequest())).isEqualTo(15L);
	}

	@Test
	@DisplayName("Safely_토큰이_없거나_만료_위조된_경우_예외_없이_null")
	void extractMemberIdSafely_returnsNullInsteadOfThrowing() {
		assertThat(jwtUtil.extractMemberIdSafely(requestWith(null))).isNull();
		assertThat(jwtUtil.extractMemberIdSafely(expiredRequest())).isNull();
		assertThat(jwtUtil.extractMemberIdSafely(forgedRequest())).isNull();
		assertThat(jwtUtil.extractMemberIdSafely(requestWith("Bearer not-a-jwt"))).isNull();
	}

	@Test
	@DisplayName("StringSafely_유효한_토큰이면_로그인_ID를_반환")
	void extractMemberIdStringSafely_validToken() {
		// 숫자 PK가 아니라 로그인 ID(memberId)를 돌려준다
		assertThat(jwtUtil.extractMemberIdStringSafely(validRequest())).isEqualTo("tester01");
	}

	@Test
	@DisplayName("StringSafely_토큰이_없거나_만료_위조된_경우_예외_없이_null")
	void extractMemberIdStringSafely_returnsNullInsteadOfThrowing() {
		assertThat(jwtUtil.extractMemberIdStringSafely(requestWith(null))).isNull();
		assertThat(jwtUtil.extractMemberIdStringSafely(expiredRequest())).isNull();
		assertThat(jwtUtil.extractMemberIdStringSafely(forgedRequest())).isNull();
		assertThat(jwtUtil.extractMemberIdStringSafely(requestWith("Bearer not-a-jwt"))).isNull();
	}
}
