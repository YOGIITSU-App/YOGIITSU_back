package com.YOGIITSU.config;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConfigurationProperties(prefix = "tmap")
@Getter
@Setter
public class TmapProperties {

	/** TMAP appKey — 로그·응답에 절대 노출 금지 */
	private String appKey;

	private String baseUrl;
	private int dailyLimit;
	private int uncachedLimit;
	private int uncachedIpPerMinute;
	private int uncachedIpPerDay;
	private double snapThresholdMeters;
	private Campus campus = new Campus();

	@PostConstruct
	void warnIfCampusBoundsNotSet() {
		if (campus.latMin == 0.0 && campus.latMax == 0.0
				&& campus.lonMin == 0.0 && campus.lonMax == 0.0) {
			log.warn("tmap.campus 바운딩 박스가 설정되지 않았습니다 (모두 0.0). "
					+ "현재위치 출발 요청이 모두 FALLBACK으로 처리됩니다.");
		}
	}

	@Getter
	@Setter
	public static class Campus {
		private double latMin;
		private double latMax;
		private double lonMin;
		private double lonMax;
	}
}