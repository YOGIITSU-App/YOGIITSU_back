package com.YOGIITSU.scheduler;

import com.YOGIITSU.service.CafeteriaCrawler;
import com.YOGIITSU.service.CafeteriaSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.LocalDate;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;

@Slf4j
@Component
@RequiredArgsConstructor
public class CafeteriaScheduler {

	private final CafeteriaCrawler crawler;
	private final CafeteriaSyncService sync;
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	/** 수집 0건 알림을 마지막으로 남긴 날짜 (같은 날 반복 알림 방지) */
	private volatile LocalDate lastEmptyCrawlAlertDate;

	@EventListener(ApplicationReadyEvent.class)
	@SchedulerLock(name = "cafeteria.startup", lockAtLeastFor = "PT10S", lockAtMostFor = "PT15M")
	public void init() {
		runSync("startup");
	}

	// 매주 월요일 06:05
	@Scheduled(cron = "0 5 6 ? * MON", zone = "Asia/Seoul")
	@SchedulerLock(name = "cafeteria.syncWeekly", lockAtLeastFor = "PT10S", lockAtMostFor = "PT15M")
	public void syncWeekly() {
		runSync("weekly");
	}

	// 평일 08:00 보정 실행
	@Scheduled(cron = "0 0 8 ? * MON-FRI", zone = "Asia/Seoul")
	@SchedulerLock(name = "cafeteria.syncDailyRetry", lockAtLeastFor = "PT10S", lockAtMostFor = "PT15M")
	public void syncDailyRetry() {
		runSync("daily-retry");
	}

	// 월요일 09:00 ~ 13:00 매시 정각 (총 5번 실행)
	@Scheduled(cron = "0 0 9-13 ? * MON", zone = "Asia/Seoul")
	@SchedulerLock(name = "cafeteria.syncMondayHourly", lockAtLeastFor = "PT10S", lockAtMostFor = "PT70M")
	public void syncMondayHourly() {
		runSync("monday-hourly");
	}

	/**
	 * 모든 식당이 "구조 변경" 또는 "접속 실패"이면 학교 페이지의 주소나 구조가 바뀌었을 가능성이 크다.
	 * ERROR 로그를 남겨 알림이 가게 하되, 하루에 여러 번 실행되므로 같은 날에는 한 번만 남긴다.
	 * 한 곳이라도 메뉴 미게시(빈 식단표)이거나 수집되었다면 페이지는 정상이므로 알리지 않는다. (주말·방학)
	 */
	private void alertBrokenPagesOncePerDay(String tag, LocalDate monday, LocalDate today,
		CafeteriaCrawler.CrawlResult result) {
		if (today.equals(lastEmptyCrawlAlertDate)) {
			log.warn("[식단 {}] {} 주차 모든 식단 페이지를 읽지 못함 (오늘 이미 알림): {}", tag, monday, result.statuses());
			return;
		}
		lastEmptyCrawlAlertDate = today;
		log.error("[식단 {}] {} 주차 모든 식단 페이지를 읽지 못했습니다. 학교 식단 페이지의 주소나 구조가 바뀌었는지 확인이 필요합니다. 장소별 상태: {}",
			tag, monday, result.statuses());
	}

	private void runSync(String tag) {
		try {
			LocalDate today = LocalDate.now(KST);
			LocalDate monday = CafeteriaCrawler.mondayOf(today);
			// 토/일은 다음 주 메뉴가 게시되어 있을 가능성이 높아 다음 주를 수집 대상으로 둔다.
			// 실제 메뉴 날짜는 크롤러가 페이지의 게시 기간으로 정한다.
			if (today.getDayOfWeek() == DayOfWeek.SATURDAY
				|| today.getDayOfWeek() == DayOfWeek.SUNDAY) {
				monday = monday.plusWeeks(1);
			}
			CafeteriaCrawler.CrawlResult result = crawler.crawl(monday);
			var rows = result.rows();
			if (result.allPlacesBroken()) {
				alertBrokenPagesOncePerDay(tag, monday, today, result);
			} else if (rows.isEmpty()) {
				log.info("[식단 {}] 게시된 메뉴 없음 (주말·방학 등): {}", tag, result.statuses());
			}
			sync.sync(rows);
			LocalDate savedWeek = rows.isEmpty() ? monday : rows.get(0).versionWeek();
			log.info("[식단 {}] {} 주차 {}건 처리", tag, savedWeek, rows.size());
		} catch (Exception e) {
			log.error("[식단 {}] 동기화 실패", tag, e);
		}
	}
}