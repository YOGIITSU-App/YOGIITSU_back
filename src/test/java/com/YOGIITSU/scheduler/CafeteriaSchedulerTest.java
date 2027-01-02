package com.YOGIITSU.scheduler;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import com.YOGIITSU.service.CafeteriaCrawler;
import com.YOGIITSU.service.CafeteriaCrawler.CrawlResult;
import com.YOGIITSU.service.CafeteriaCrawler.PlaceStatus;
import java.util.LinkedHashMap;
import java.util.Map;
import com.YOGIITSU.service.CafeteriaCrawler.ParsedRow;
import com.YOGIITSU.service.CafeteriaSyncService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CafeteriaSchedulerTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	@Mock
	private CafeteriaCrawler crawler;

	@Mock
	private CafeteriaSyncService sync;

	@InjectMocks
	private CafeteriaScheduler scheduler;

	private static ParsedRow row(LocalDate monday) {
		return new ParsedRow("ACE교육관", "학생식당", monday, "중식", null, "비빔밥", monday, "hash");
	}

	private static CrawlResult collected(List<ParsedRow> rows) {
		return new CrawlResult(rows, Map.of("ACE교육관-학생식당", PlaceStatus.COLLECTED));
	}

	private static CrawlResult statuses(PlaceStatus... values) {
		Map<String, PlaceStatus> map = new LinkedHashMap<>();
		for (int i = 0; i < values.length; i++) {
			map.put("장소" + i, values[i]);
		}
		return new CrawlResult(List.of(), map);
	}

	@Test
	@DisplayName("수집한_식단을_그대로_동기화에_넘김")
	void syncWeekly_passesCrawledRowsToSync() {
		List<ParsedRow> rows = List.of(row(LocalDate.of(2026, 12, 28)));
		when(crawler.crawl(any())).thenReturn(collected(rows));

		scheduler.syncWeekly();

		verify(sync).sync(rows);
	}

	@Test
	@DisplayName("평일에는_이번_주_주말에는_다음_주_월요일_기준으로_수집")
	void crawlsTargetWeekMonday() {
		when(crawler.crawl(any())).thenReturn(statuses(PlaceStatus.NOT_POSTED));
		LocalDate today = LocalDate.now(KST);
		LocalDate expected = today.with(DayOfWeek.MONDAY);
		if (today.getDayOfWeek() == DayOfWeek.SATURDAY || today.getDayOfWeek() == DayOfWeek.SUNDAY) {
			expected = expected.plusWeeks(1);
		}

		scheduler.syncDailyRetry();

		ArgumentCaptor<LocalDate> monday = ArgumentCaptor.forClass(LocalDate.class);
		verify(crawler).crawl(monday.capture());
		assertThat(monday.getValue()).isEqualTo(expected);
		assertThat(monday.getValue().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
	}

	@Test
	@DisplayName("모든_식단_페이지가_구조_변경이나_접속_실패면_ERROR_로그를_하루에_한_번만_남김")
	void allPagesBroken_logsErrorOncePerDay() {
		Logger logger = (Logger) LoggerFactory.getLogger(CafeteriaScheduler.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			when(crawler.crawl(any())).thenReturn(statuses(PlaceStatus.STRUCTURE_CHANGED, PlaceStatus.FETCH_FAILED));

			scheduler.syncWeekly();
			scheduler.syncDailyRetry();
			scheduler.syncMondayHourly();

			assertThat(appender.list).filteredOn(e -> e.getLevel() == Level.ERROR)
				.hasSize(1)
				.first()
				.extracting(ILoggingEvent::getFormattedMessage).asString()
				.contains("모든 식단 페이지를 읽지 못했습니다", "STRUCTURE_CHANGED", "FETCH_FAILED");
			assertThat(appender.list).filteredOn(e -> e.getLevel() == Level.WARN).hasSize(2);
		} finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	@DisplayName("수집_결과가_있으면_0건_알림을_남기지_않음")
	void nonEmptyCrawl_doesNotLogError() {
		Logger logger = (Logger) LoggerFactory.getLogger(CafeteriaScheduler.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			when(crawler.crawl(any())).thenReturn(collected(List.of(row(LocalDate.of(2026, 12, 28)))));

			scheduler.syncWeekly();

			assertThat(appender.list).noneMatch(e -> e.getLevel() == Level.ERROR);
		} finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	@DisplayName("메뉴_미게시(빈_식단표)인_장소가_있으면_0건이어도_ERROR를_남기지_않음")
	void notPosted_doesNotLogError() {
		Logger logger = (Logger) LoggerFactory.getLogger(CafeteriaScheduler.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			// 주말: ACE교육관은 빈 식단표, 문화예술융합대학은 페이지 중단(#366)
			when(crawler.crawl(any())).thenReturn(
				statuses(PlaceStatus.NOT_POSTED, PlaceStatus.NOT_POSTED, PlaceStatus.STRUCTURE_CHANGED));

			scheduler.syncWeekly();

			assertThat(appender.list).noneMatch(e -> e.getLevel() == Level.ERROR);
			assertThat(appender.list).anyMatch(e -> e.getLevel() == Level.INFO
				&& e.getFormattedMessage().contains("게시된 메뉴 없음"));
		} finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	@DisplayName("CrawlResult_모든_장소가_깨졌는지_판단")
	void crawlResult_allPlacesBroken() {
		assertThat(statuses(PlaceStatus.STRUCTURE_CHANGED, PlaceStatus.FETCH_FAILED).allPlacesBroken()).isTrue();
		assertThat(statuses(PlaceStatus.STRUCTURE_CHANGED, PlaceStatus.NOT_POSTED).allPlacesBroken()).isFalse();
		assertThat(statuses(PlaceStatus.COLLECTED, PlaceStatus.FETCH_FAILED).allPlacesBroken()).isFalse();
		assertThat(statuses().allPlacesBroken()).isFalse();
	}

	@Test
	@DisplayName("수집이_실패해도_예외를_던지지_않고_동기화는_건너뜀")
	void crawlFailure_isSwallowedAndSyncSkipped() {
		when(crawler.crawl(any())).thenThrow(new IllegalStateException("crawl failed"));

		assertThatCode(() -> scheduler.syncMondayHourly()).doesNotThrowAnyException();

		verify(sync, never()).sync(anyList());
	}

	@Test
	@DisplayName("동기화가_실패해도_예외를_던지지_않음")
	void syncFailure_isSwallowed() {
		when(crawler.crawl(any())).thenReturn(statuses(PlaceStatus.NOT_POSTED));
		doThrow(new IllegalStateException("db down")).when(sync).sync(anyList());

		assertThatCode(() -> scheduler.init()).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("서버_시작과_각_예약_실행이_모두_수집과_동기화를_한_번씩_수행")
	void everyTriggerRunsCrawlAndSync() {
		when(crawler.crawl(any())).thenReturn(statuses(PlaceStatus.NOT_POSTED));

		scheduler.init();
		scheduler.syncWeekly();
		scheduler.syncDailyRetry();
		scheduler.syncMondayHourly();

		verify(crawler, times(4)).crawl(any());
		verify(sync, times(4)).sync(anyList());
	}
}
