package com.YOGIITSU.alert;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청 처리 중 남는 로그에 요청 정보(메서드 + 경로)를 붙인다.
 * 오류 알림에서 어떤 API에서 발생했는지 알 수 있도록 하기 위함이다.
 * 쿼리 문자열은 민감한 값이 포함될 수 있어 기록하지 않는다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestMdcFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
		FilterChain filterChain) throws ServletException, IOException {
		MDC.put(DiscordErrorAlertAppender.MDC_REQUEST, request.getMethod() + " " + request.getRequestURI());
		try {
			filterChain.doFilter(request, response);
		} finally {
			MDC.remove(DiscordErrorAlertAppender.MDC_REQUEST);
		}
	}
}
