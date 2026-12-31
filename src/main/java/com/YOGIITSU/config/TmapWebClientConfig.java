package com.YOGIITSU.config;

import io.netty.channel.ChannelOption;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

/**
 * TMAP API 전용 WebClient — connect 3초, response 5초 타임아웃
 * appKey는 defaultHeader로 한 번만 설정한다.
 */
@Configuration
@RequiredArgsConstructor
public class TmapWebClientConfig {

	private static final int CONNECT_TIMEOUT_MS = 3_000;
	private static final Duration RESPONSE_TIMEOUT = Duration.ofSeconds(5);

	private final TmapProperties tmapProperties;

	@Bean
	public WebClient tmapWebClient(WebClient.Builder builder) {
		HttpClient httpClient = HttpClient.create()
			.option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECT_TIMEOUT_MS)
			.responseTimeout(RESPONSE_TIMEOUT);

		return builder
			.baseUrl(tmapProperties.getBaseUrl())
			.defaultHeader("appKey", tmapProperties.getAppKey())
			.clientConnector(new ReactorClientHttpConnector(httpClient))
			.build();
	}
}