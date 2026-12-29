package com.YOGIITSU.util;

import com.YOGIITSU.exception.external.AppleVerificationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Apple identityToken 검증 중 네트워크 접속 전에 끝나는 분기만 다룬다.
 * (공개키 조회 주소가 코드에 고정되어 있어 서명 검증 이후 단계는 외부 접속 없이 실행할 수 없다.)
 */
class AppleJwtUtilTest {

	@Test
	@DisplayName("JWT_형식이_아닌_identityToken은_공개키_조회_전에_거부")
	void malformedIdentityToken_rejectedBeforeFetchingKeys() {
		assertThatThrownBy(() -> AppleJwtUtil.verifyAndGetClaims("not-a-jwt"))
			.isInstanceOf(AppleVerificationException.class);
	}

	@Test
	@DisplayName("null_identityToken은_거부")
	void nullIdentityToken_rejected() {
		assertThatThrownBy(() -> AppleJwtUtil.verifyAndGetClaims(null))
			.isInstanceOf(AppleVerificationException.class);
	}
}
