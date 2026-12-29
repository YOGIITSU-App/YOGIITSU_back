package com.YOGIITSU.jwt;

import com.YOGIITSU.dto.ResponseDto.TokenResponseDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * JWT 인증 필터 검증: 토큰 상태에 따라 인증 정보를 넣거나, 401 응답으로 요청을 끊는지 확인한다.
 */
class JwtAuthenticationFilterTest {

	private static final String SECRET_KEY = "dGVzdFNlY3JldEtleUZvckpXVFRva2VuUHJvdmlkZXJUZXN0aW5nUHVycG9zZXM=";
	private static final String OTHER_SECRET_KEY = "b3RoZXJTZWNyZXRLZXlGb3JKV1RUb2tlblByb3ZpZGVyVGVzdGluZ1B1cnBvc2U=";

	private final ObjectMapper objectMapper = new ObjectMapper();

	private JwtTokenProvider jwtTokenProvider;
	private JwtAuthenticationFilter filter;
	private MockHttpServletResponse response;
	private MockFilterChain chain;

	@BeforeEach
	void setUp() {
		jwtTokenProvider = provider(SECRET_KEY, 3_600_000L);
		filter = new JwtAuthenticationFilter(jwtTokenProvider);
		response = new MockHttpServletResponse();
		chain = new MockFilterChain();
		SecurityContextHolder.clearContext();
	}

	@AfterEach
	void tearDown() {
		SecurityContextHolder.clearContext();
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

	private static MockHttpServletRequest request(String uri, String authorizationHeader) {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
		if (authorizationHeader != null) {
			request.addHeader("Authorization", authorizationHeader);
		}
		return request;
	}

	private static String expiredAccessToken() {
		return issue(provider(SECRET_KEY, -60_000L)).getAccessToken();
	}

	private boolean passedToNextFilter() {
		return chain.getRequest() != null;
	}

	private void assertRejected(String expectedCode) throws Exception {
		assertThat(passedToNextFilter()).as("다음 필터로 넘어가지 않아야 한다").isFalse();
		assertThat(response.getStatus()).isEqualTo(401);
		assertThat(response.getContentType()).startsWith("application/json");
		JsonNode body = objectMapper.readTree(response.getContentAsString(StandardCharsets.UTF_8));
		assertThat(body.get("code").asText()).isEqualTo(expectedCode);
		assertThat(body.get("status").asInt()).isEqualTo(401);
		assertThat(body.get("message").asText()).isNotBlank();
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
	}

	@Test
	@DisplayName("유효한_액세스토큰이면_인증_정보를_넣고_다음_필터로_넘김")
	void validToken_setsAuthentication() throws Exception {
		String token = issue(jwtTokenProvider).getAccessToken();

		filter.doFilter(request("/buildings", "Bearer " + token), response, chain);

		assertThat(passedToNextFilter()).isTrue();
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		assertThat(authentication).isNotNull();
		assertThat(authentication.getPrincipal()).isInstanceOf(CustomUserDetails.class);
		CustomUserDetails principal = (CustomUserDetails) authentication.getPrincipal();
		assertThat(principal.getId()).isEqualTo(15L);
		assertThat(principal.getMemberId()).isEqualTo("tester01");
		assertThat(authentication.getAuthorities()).extracting("authority").containsExactly("ROLE_USER");
	}

	@Test
	@DisplayName("토큰이_없으면_인증_없이_다음_필터로_넘김")
	void noToken_passesThroughUnauthenticated() throws Exception {
		filter.doFilter(request("/buildings", null), response, chain);

		assertThat(passedToNextFilter()).isTrue();
		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
	}

	@Test
	@DisplayName("Bearer_형식이_아닌_헤더는_토큰_없음으로_처리")
	void nonBearerHeader_passesThroughUnauthenticated() throws Exception {
		String token = issue(jwtTokenProvider).getAccessToken();

		filter.doFilter(request("/buildings", "Basic " + token), response, chain);

		assertThat(passedToNextFilter()).isTrue();
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
	}

	@Test
	@DisplayName("만료된_토큰이면_401_TOKEN_EXPIRED_응답")
	void expiredToken_rejectedWithTokenExpired() throws Exception {
		filter.doFilter(request("/buildings", "Bearer " + expiredAccessToken()), response, chain);

		assertRejected("AUTH_003");
	}

	@Test
	@DisplayName("형식이_잘못된_토큰이면_401_INVALID_TOKEN_응답")
	void malformedToken_rejectedWithInvalidToken() throws Exception {
		filter.doFilter(request("/buildings", "Bearer not-a-jwt"), response, chain);

		assertRejected("AUTH_002");
	}

	@Test
	@DisplayName("다른_키로_서명된_토큰이면_401_INVALID_TOKEN_응답")
	void forgedToken_rejectedWithInvalidToken() throws Exception {
		String forged = issue(provider(OTHER_SECRET_KEY, 3_600_000L)).getAccessToken();

		filter.doFilter(request("/buildings", "Bearer " + forged), response, chain);

		assertRejected("AUTH_002");
	}

	@Test
	@DisplayName("리프레시토큰을_액세스토큰_자리에_넣으면_401_INVALID_TOKEN_응답")
	void refreshTokenAsAccessToken_rejected() throws Exception {
		String refreshToken = issue(jwtTokenProvider).getRefreshToken();

		filter.doFilter(request("/buildings", "Bearer " + refreshToken), response, chain);

		assertRejected("AUTH_002");
	}

	@Test
	@DisplayName("거부할_때_이전에_남아_있던_인증_정보를_지움")
	void rejection_clearsExistingAuthentication() throws Exception {
		SecurityContextHolder.getContext().setAuthentication(
			new UsernamePasswordAuthenticationToken("someone", "", List.of()));

		filter.doFilter(request("/buildings", "Bearer " + expiredAccessToken()), response, chain);

		assertRejected("AUTH_003");
	}

	@Test
	@DisplayName("토큰_재발급_경로는_만료된_토큰이어도_검증_없이_통과")
	void reissuePath_skipsValidation() throws Exception {
		filter.doFilter(request("/auth/reissue", "Bearer " + expiredAccessToken()), response, chain);

		assertThat(passedToNextFilter()).isTrue();
		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
	}

	@Test
	@DisplayName("비밀번호_찾기_경로는_잘못된_토큰이_있어도_검증_없이_통과")
	void findPasswordPath_skipsValidation() throws Exception {
		filter.doFilter(request("/members/find-password", "Bearer not-a-jwt"), response, chain);

		assertThat(passedToNextFilter()).isTrue();
		assertThat(response.getStatus()).isEqualTo(200);
	}
}
