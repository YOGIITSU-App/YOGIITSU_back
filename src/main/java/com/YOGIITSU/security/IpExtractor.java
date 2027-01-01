package com.YOGIITSU.security;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Optional;

/**
 * HTTP 요청에서 클라이언트 IP를 추출한다.
 * <ul>
 *   <li>remoteAddr가 사설·루프백(nginx 경유)이면 X-Real-IP 헤더를 사용한다.</li>
 *   <li>remoteAddr가 공인 IP(직접 접근)이면 X-Real-IP를 무시하고 remoteAddr를 사용한다.
 *       직접 접근 시 클라이언트가 X-Real-IP를 위조할 수 있으므로 신뢰하지 않는다.</li>
 *   <li>결과 IP가 사설·루프백이거나 형식이 잘못됐으면 Optional.empty()를 반환한다.</li>
 * </ul>
 * DNS 조회가 일어나지 않도록 IP 리터럴 형식만 처리한다.
 */
public final class IpExtractor {

	private IpExtractor() {}

	public static Optional<String> extract(HttpServletRequest request) {
		String remoteAddr = request.getRemoteAddr();
		String ip;
		if (isPrivateOrLoopback(remoteAddr)) {
			// nginx 경유: X-Real-IP ($remote_addr) 신뢰
			String realIp = request.getHeader("X-Real-IP");
			ip = (realIp != null && !realIp.isBlank()) ? realIp.trim() : remoteAddr;
		} else {
			// 직접 접근: 클라이언트가 X-Real-IP를 위조할 수 있으므로 무시하고 remoteAddr 사용
			ip = remoteAddr;
		}
		if (isPrivateOrLoopback(ip)) {
			return Optional.empty();
		}
		return Optional.of(ip);
	}

	/**
	 * IP 문자열이 사설·루프백 대역이면 true.
	 * DNS 조회 방지를 위해 IPv4(숫자+점) 또는 IPv6(콜론 포함) 형식만 처리한다.
	 * 커버 범위:
	 *   IPv4: 127.x, 10.x, 172.16-31.x, 192.168.x, 169.254.x
	 *   IPv6: ::1(루프백), fe80::/10(링크로컬), fec0::/10(구 사이트로컬), fc00::/7(유니크 로컬)
	 */
	static boolean isPrivateOrLoopback(String ip) {
		if (ip == null || ip.isBlank()) return true;
		// IPv6 zone ID 제거 (예: fe80::1%eth0)
		String stripped = ip.contains("%") ? ip.substring(0, ip.indexOf('%')) : ip;
		// DNS 조회 방지: IPv4(숫자+점) 또는 IPv6(콜론 포함) 형식만 허용
		if (!stripped.matches("[0-9.]+") && !stripped.contains(":")) return true;
		try {
			InetAddress addr = InetAddress.getByName(stripped);
			if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()) {
				return true;
			}
			// IPv6 unique local (fc00::/7) — Java isSiteLocalAddress()가 커버하지 않는 경우 보완
			if (addr instanceof Inet6Address) {
				byte[] bytes = addr.getAddress();
				return (bytes[0] & 0xFE) == 0xFC;
			}
			return false;
		} catch (Exception e) {
			return true;
		}
	}
}
