package com.YOGIITSU.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class IpExtractorTest {

	// ------------------------------------------------------------------ extract --

	@Test
	@DisplayName("공인_remoteAddr_X-Real-IP_무시하고_remoteAddr_반환")
	void 공인_remoteAddr는_X_Real_IP_무시() {
		MockHttpServletRequest req = new MockHttpServletRequest();
		req.setRemoteAddr("1.2.3.4");
		req.addHeader("X-Real-IP", "9.9.9.9"); // 위조된 헤더

		Optional<String> ip = IpExtractor.extract(req);

		assertThat(ip).hasValue("1.2.3.4");
	}

	@Test
	@DisplayName("사설_remoteAddr_X-Real-IP_정상_X-Forwarded-For_위조_X-Real-IP_사용")
	void 사설_remoteAddr_X_Real_IP_사용() {
		MockHttpServletRequest req = new MockHttpServletRequest();
		req.setRemoteAddr("127.0.0.1");         // nginx 경유
		req.addHeader("X-Real-IP", "5.6.7.8");  // 실제 클라이언트 IP
		req.addHeader("X-Forwarded-For", "evil.injected.ip, 5.6.7.8"); // 위조 무시

		Optional<String> ip = IpExtractor.extract(req);

		assertThat(ip).hasValue("5.6.7.8");
	}

	@Test
	@DisplayName("사설_remoteAddr_X-Real-IP_없으면_빈값")
	void 사설_remoteAddr_X_Real_IP_없으면_empty() {
		MockHttpServletRequest req = new MockHttpServletRequest();
		req.setRemoteAddr("127.0.0.1"); // X-Real-IP 없음

		Optional<String> ip = IpExtractor.extract(req);

		assertThat(ip).isEmpty();
	}

	@Test
	@DisplayName("사설_remoteAddr_X-Real-IP도_사설이면_빈값")
	void 사설_remoteAddr_X_Real_IP도_사설이면_empty() {
		MockHttpServletRequest req = new MockHttpServletRequest();
		req.setRemoteAddr("10.0.0.1");
		req.addHeader("X-Real-IP", "192.168.1.1");

		Optional<String> ip = IpExtractor.extract(req);

		assertThat(ip).isEmpty();
	}

	@Test
	@DisplayName("루프백_remoteAddr_X-Real-IP_공인IP_반환")
	void 루프백_remoteAddr_공인_X_Real_IP_반환() {
		MockHttpServletRequest req = new MockHttpServletRequest();
		req.setRemoteAddr("::1");               // IPv6 루프백 (nginx 경유)
		req.addHeader("X-Real-IP", "3.4.5.6");

		Optional<String> ip = IpExtractor.extract(req);

		assertThat(ip).hasValue("3.4.5.6");
	}

	// ------------------------------------------------------------------ isPrivateOrLoopback --

	@Test
	@DisplayName("isPrivateOrLoopback_IPv4_루프백")
	void 루프백_IPv4() {
		assertThat(IpExtractor.isPrivateOrLoopback("127.0.0.1")).isTrue();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_IPv6_루프백")
	void 루프백_IPv6() {
		assertThat(IpExtractor.isPrivateOrLoopback("::1")).isTrue();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_10_대역")
	void 사설_10() {
		assertThat(IpExtractor.isPrivateOrLoopback("10.0.0.1")).isTrue();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_172_16_대역")
	void 사설_172_16() {
		assertThat(IpExtractor.isPrivateOrLoopback("172.16.0.1")).isTrue();
		assertThat(IpExtractor.isPrivateOrLoopback("172.31.255.255")).isTrue();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_192_168_대역")
	void 사설_192_168() {
		assertThat(IpExtractor.isPrivateOrLoopback("192.168.0.1")).isTrue();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_IPv6_unique_local_fc00")
	void 사설_IPv6_fc00() {
		assertThat(IpExtractor.isPrivateOrLoopback("fc00::1")).isTrue();
		assertThat(IpExtractor.isPrivateOrLoopback("fd12:3456:789a::1")).isTrue();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_IPv6_link_local")
	void 사설_IPv6_link_local() {
		assertThat(IpExtractor.isPrivateOrLoopback("fe80::1")).isTrue();
		assertThat(IpExtractor.isPrivateOrLoopback("fe80::1%eth0")).isTrue(); // 인터페이스 ID 포함
	}

	@Test
	@DisplayName("isPrivateOrLoopback_공인_IPv4_false")
	void 공인_IPv4() {
		assertThat(IpExtractor.isPrivateOrLoopback("1.2.3.4")).isFalse();
		assertThat(IpExtractor.isPrivateOrLoopback("8.8.8.8")).isFalse();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_공인_IPv6_false")
	void 공인_IPv6() {
		assertThat(IpExtractor.isPrivateOrLoopback("2001:db8::1")).isFalse();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_null_또는_빈값")
	void null_또는_빈값() {
		assertThat(IpExtractor.isPrivateOrLoopback(null)).isTrue();
		assertThat(IpExtractor.isPrivateOrLoopback("")).isTrue();
		assertThat(IpExtractor.isPrivateOrLoopback("   ")).isTrue();
	}

	@Test
	@DisplayName("isPrivateOrLoopback_형식_불량_true")
	void 형식_불량() {
		assertThat(IpExtractor.isPrivateOrLoopback("hostname.example.com")).isTrue();
		assertThat(IpExtractor.isPrivateOrLoopback("not-an-ip")).isTrue();
		assertThat(IpExtractor.isPrivateOrLoopback("1:2:3")).isTrue(); // 불완전한 IPv6
	}
}
