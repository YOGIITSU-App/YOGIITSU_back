package com.YOGIITSU.scheduler;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import com.YOGIITSU.service.CafeteriaCrawler;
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

	@Test
	@DisplayName("수집한_식단을_그대로_동기화에_넘김")
	void syncWeekly_passesCrawledRowsToSync() {
		List<ParsedRow> rows = List.of(row(LocalDate.of(2026, 12, 28)));
		when(crawler.fetchAll(any())).thenReturn(rows);

		scheduler.syncWeekly();

		verify(sync).sync(rows);
	}

	@Test
	@DisplayName("평일에는_이번_주_주말에는_다음_주_월요일_기준으로_수집")
	void crawlsTargetWeekMonday() {
		when(crawler.fetchAll(any())).thenReturn(List.of());
		LocalDate today = LocalDate.now(KST);
		LocalDate expected = today.with(DayOfWeek.MONDAY);
		if (today.getDayOfWeek() == DayOfWeek.SATURDAY || today.getDayOfWeek() == DayOfWeek.SUNDAY) {
			expected = expected.plusWeeks(1);
		}

		scheduler.syncDailyRetry();

		ArgumentCaptor<LocalDate> monday = ArgumentCaptor.forClass(LocalDate.class);
		verify(crawler).fetchAll(monday.capture());
		assertThat(monday.getValue()).isEqualTo(expected);
		assertThat(monday.getValue().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
	}

	@Test
	@DisplayName("모든_식당의_수집_결과가_0건이면_ERROR_로그를_하루에_한_번만_남김")
	void emptyCrawl_logsErrorOncePerDay() {
		Logger logger = (Logger) LoggerFactory.getLogger(CafeteriaScheduler.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			when(crawler.fetchAll(any())).thenReturn(List.of());

			scheduler.syncWeekly();
			scheduler.syncDailyRetry();
			scheduler.syncMondayHourly();

			assertThat(appender.list).filteredOn(e -> e.getLevel() == Level.ERROR)
				.hasSize(1)
				.first()
				.extracting(ILoggingEvent::getFormattedMessage).asString()
				.contains("0건", "확인이 필요합니다");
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
			when(crawler.fetchAll(any())).thenReturn(List.of(row(LocalDate.of(2026, 12, 28))));

			scheduler.syncWeekly();

			assertThat(appender.list).noneMatch(e -> e.getLevel() == Level.ERROR);
		} finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	@DisplayName("수집이_실패해도_예외를_던지지_않고_동기화는_건너뜀")
	void crawlFailure_isSwallowedAndSyncSkipped() {
		when(crawler.fetchAll(any())).thenThrow(new IllegalStateException("crawl failed"));

		assertThatCode(() -> scheduler.syncMondayHourly()).doesNotThrowAnyException();

		verify(sync, never()).sync(anyList());
	}

	@Test
	@DisplayName("동기화가_실패해도_예외를_던지지_않음")
	void syncFailure_isSwallowed() {
		when(crawler.fetchAll(any())).thenReturn(List.of());
		doThrow(new IllegalStateException("db down")).when(sync).sync(anyList());

		assertThatCode(() -> scheduler.init()).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("서버_시작과_각_예약_실행이_모두_수집과_동기화를_한_번씩_수행")
	void everyTriggerRunsCrawlAndSync() {
		when(crawler.fetchAll(any())).thenReturn(List.of());

		scheduler.init();
		scheduler.syncWeekly();
		scheduler.syncDailyRetry();
		scheduler.syncMondayHourly();

		verify(crawler, times(4)).fetchAll(any());
		verify(sync, times(4)).sync(anyList());
	}
}
