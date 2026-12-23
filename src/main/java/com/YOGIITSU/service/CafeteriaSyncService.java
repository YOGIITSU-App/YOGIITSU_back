package com.YOGIITSU.service;

import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.YOGIITSU.exception.resource.ResourceException;

@Slf4j
@Service
@RequiredArgsConstructor
public class CafeteriaSyncService {

	private final CafeteriaMenuWriter menuWriter;

	/**
	 * 수집한 학식 행을 저장한다.
	 * 행마다 독립된 트랜잭션(CafeteriaMenuWriter)으로 저장하므로, 한 행의 오류는 그 행만 건너뛴다.
	 * (전체를 하나의 트랜잭션으로 묶으면 한 행의 DB 오류로 트랜잭션이 rollback-only가 되어 전체가 실패한다)
	 */
	public void sync(List<CafeteriaCrawler.ParsedRow> rows) {
		if (rows == null || rows.isEmpty()) {
			log.warn("[식단] 이번 실행에서 수집된 행이 없습니다. 삭제 정리는 수행하지 않습니다.");
			return;
		}

		// 이번 동기화에서 감지된 "가장 최신 주차"를 기준으로 유지
		LocalDate latestWeek = rows.stream()
			.map(CafeteriaCrawler.ParsedRow::versionWeek)
			.max(LocalDate::compareTo)
			.orElseThrow();

		int upserts = 0;
		int skipped = 0;
		int failed = 0;

		for (var r : rows) {
			try {
				switch (menuWriter.upsert(r)) {
					case SAVED -> upserts++;
					case PLACEHOLDER -> skipped++;
					case UNCHANGED -> {
					}
				}

			} catch (ResourceException re) {
				skipped++;
				failed++;
				log.warn("[식단] 동기화 스킵(리소스 오류): building='{}', place='{}', date={}, detail={}",
					r.building(), r.placeName(), r.mealDate(), re.getDetailMessage());

			} catch (RuntimeException e) {
				skipped++;
				failed++;
				log.warn("[식단] 동기화 스킵(행 처리 오류): building='{}', place='{}', date={}, msg={}",
					r.building(), r.placeName(), r.mealDate(), e.getMessage());
			}
		}

		// 모든 행이 오류로 실패했다면(DB 장애 등) 기존 메뉴를 지우지 않는다.
		if (failed == rows.size()) {
			log.error("[식단] 모든 행({}건)의 저장에 실패했습니다. 삭제 정리는 수행하지 않습니다.", failed);
			return;
		}

		// 업서트가 끝난 뒤, 최신 주차 이외의 데이터는 모두 정리
		int deleted = menuWriter.deleteOtherWeeks(latestWeek);

		log.info("[식단] 동기화 완료: upsert {}건, 삭제 {}건, 스킵 {}건, 유지 주차={}", upserts, deleted, skipped,
			latestWeek);
	}
}
