package com.YOGIITSU.scheduler;

import com.YOGIITSU.repository.RecentSearchRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SearchCleanupSchedulerTest {

	@Mock
	private RecentSearchRepository recentSearchRepository;

	@InjectMocks
	private SearchCleanupScheduler scheduler;

	@Test
	@DisplayName("30일보다_오래된_검색어만_삭제_대상으로_넘김")
	void deleteOldSearches_usesThirtyDayThreshold() {
		LocalDateTime before = LocalDateTime.now();

		scheduler.deleteOldSearches();

		ArgumentCaptor<LocalDateTime> threshold = ArgumentCaptor.forClass(LocalDateTime.class);
		verify(recentSearchRepository).deleteBySearchedAtBefore(threshold.capture());

		// 기준 시각은 실행 시점의 30일 전이다
		Duration diff = Duration.between(threshold.getValue(), before.minusDays(30)).abs();
		assertThat(diff).isLessThan(Duration.ofSeconds(5));
	}
}
