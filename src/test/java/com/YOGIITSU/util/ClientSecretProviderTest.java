package com.YOGIITSU.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Apple client_secret(JWT) 생성 검증. 테스트 안에서 만든 임시 EC 키만 사용한다.
 */
class ClientSecretProviderTest {

	private static KeyPair keyPair;
	private static String privateKeyBase64;

	@BeforeAll
	static void generateKey() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
		generator.initialize(new ECGenParameterSpec("secp256r1"));
		keyPair = generator.generateKeyPair();
		privateKeyBase64 = Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());
	}

	private static ClientSecretProvider provider(String privateKeyContent) {
		ClientSecretProvider provider = new ClientSecretProvider();
		ReflectionTestUtils.setField(provider, "teamId", "TEAM123456");
		ReflectionTestUtils.setField(provider, "keyId", "KEY1234567");
		ReflectionTestUtils.setField(provider, "clientId", "app.example.service");
		ReflectionTestUtils.setField(provider, "privateKeyContent", privateKeyContent);
		return provider;
	}

	private static Jws<Claims> parse(String clientSecret) {
		return Jwts.parser().verifyWith(keyPair.getPublic()).build().parseSignedClaims(clientSecret);
	}

	@Test
	@DisplayName("설정한_키로_서명되고_Apple이_요구하는_클레임을_담은_토큰을_생성")
	void createClientSecret_containsAppleClaims() {
		Jws<Claims> jws = parse(provider(privateKeyBase64).createClientSecret());

		assertThat(jws.getHeader().getAlgorithm()).isEqualTo("ES256");
		assertThat(jws.getHeader().getKeyId()).isEqualTo("KEY1234567");
		Claims claims = jws.getPayload();
		assertThat(claims.getIssuer()).isEqualTo("TEAM123456");
		assertThat(claims.getSubject()).isEqualTo("app.example.service");
		assertThat(claims.getAudience()).containsExactly("https://appleid.apple.com");
	}

	@Test
	@DisplayName("유효기간은_발급_후_30분")
	void createClientSecret_expiresInThirtyMinutes() {
		Claims claims = parse(provider(privateKeyBase64).createClientSecret()).getPayload();

		Duration lifetime = Duration.between(claims.getIssuedAt().toInstant(), claims.getExpiration().toInstant());
		assertThat(lifetime).isEqualTo(Duration.ofMinutes(30));
	}

	@Test
	@DisplayName("PEM_머리말과_줄바꿈이_섞인_키_문자열도_읽음")
	void createClientSecret_acceptsPemFormattedKey() {
		String pem = "-----BEGIN PRIVATE KEY-----\n"
			+ privateKeyBase64.replaceAll("(.{64})", "$1\n")
			+ "\n-----END PRIVATE KEY-----\n";

		Jws<Claims> jws = parse(provider(pem).createClientSecret());

		assertThat(jws.getPayload().getIssuer()).isEqualTo("TEAM123456");
	}

	@Test
	@DisplayName("키_문자열이_잘못되면_예외")
	void createClientSecret_invalidKey_throws() {
		assertThatThrownBy(() -> provider("not-a-valid-key").createClientSecret())
			.isInstanceOf(RuntimeException.class)
			.hasMessageContaining("client_secret");
	}
}
