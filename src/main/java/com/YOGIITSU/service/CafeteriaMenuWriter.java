package com.YOGIITSU.service;

import com.YOGIITSU.entity.Cafeteria;
import com.YOGIITSU.entity.CafeteriaMenu;
import com.YOGIITSU.exception.ErrorCode;
import com.YOGIITSU.exception.resource.ResourceException;
import com.YOGIITSU.repository.CafeteriaMenuRepository;
import com.YOGIITSU.repository.CafeteriaRepository;
import java.time.LocalDate;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 학식 메뉴 저장 단위 작업
 * 행 하나를 독립된 트랜잭션으로 저장해, 한 행의 DB 오류가 다른 행의 저장을 롤백하지 않도록 한다.
 * (CafeteriaSyncService에서 자기 호출하면 트랜잭션 프록시가 적용되지 않으므로 별도 빈으로 분리)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CafeteriaMenuWriter {

	public enum Result {
		SAVED,       // 새로 저장했거나 내용이 바뀌어 갱신함
		UNCHANGED,   // 이미 같은 내용이 저장되어 있음
		PLACEHOLDER  // "메뉴 준비 중" 등 저장하지 않는 행
	}

	// placeholder 문구 목록
	private static final Set<String> PLACEHOLDER_TOKENS = Set.of("메뉴 준비 중", "준비중", "준비 중", "-");

	private final BuildingLookupService buildingLookup;
	private final CafeteriaRepository cafeteriaRepo;
	private final CafeteriaMenuRepository menuRepo;

	private static boolean isPlaceholder(String s) {
		if (s == null) {
			return true; // null/blank도 저장 안 함
		}
		String t = s.trim();
		if (t.isEmpty()) {
			return true;
		}
		return PLACEHOLDER_TOKENS.contains(t);
	}

	/**
	 * 행 하나를 저장(업서트)한다. 실패하면 이 행의 변경만 롤백된다.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Result upsert(CafeteriaCrawler.ParsedRow r) {
		Long buildingId = buildingLookup.findBuildingIdByName(r.building())
			.orElseThrow(() ->
				new ResourceException(ErrorCode.BUILDING_NOT_FOUND,
					"building=" + r.building()));

		Cafeteria cafeteria = cafeteriaRepo.findByBuildingIdAndName(buildingId,
				r.placeName())
			.orElseGet(() -> cafeteriaRepo.save(
				Cafeteria.builder().buildingId(buildingId).name(r.placeName()).build()
			));

		// corner NOT NULL 스키마 대응: null/blank → ""
		String corner =
			(r.corner() == null || r.corner().isBlank()) ? "" : r.corner().trim();
		String mealType = (r.mealType() == null) ? "" : r.mealType().trim();
		String itemsText = (r.itemsText() == null) ? "" : r.itemsText();

		// placeholder/공백은 저장하지 않음
		if (isPlaceholder(itemsText)) {
			log.debug(
				"[식단] placeholder 스킵: cafeteriaId={}, date={}, mealType='{}', corner='{}'",
				cafeteria.getId(), r.mealDate(), mealType, corner);
			return Result.PLACEHOLDER;
		}

		// 기존 행 조회 (corner = "" 우선)
		var existing = menuRepo.findByCafeteriaIdAndMealDateAndMealTypeAndCorner(
			cafeteria.getId(), r.mealDate(), mealType, corner
		);

		// 과거 데이터에 corner가 NULL로 들어간 경우까지 보정
		if (existing.isEmpty() && corner.isEmpty()) {
			existing = menuRepo.findByCafeteriaIdAndMealDateAndMealTypeAndCornerIsNull(
				cafeteria.getId(), r.mealDate(), mealType
			);
		}

		if (existing.isPresent()) {
			var ex = existing.get();

			// 기존 NULL corner를 ""로 정규화(키 충돌 없음)
			ex.normalizeCornerIfNull();

			boolean changed =
				!itemsText.equals(ex.getItemsText()) ||
					!r.hashBody().equals(ex.getHashBody()) ||
					!r.versionWeek().equals(ex.getVersionWeek());

			if (!changed) {
				return Result.UNCHANGED;
			}
			ex.updateMenu(itemsText, r.hashBody(), r.versionWeek());
			return Result.SAVED;
		}

		menuRepo.save(CafeteriaMenu.builder()
			.cafeteriaId(cafeteria.getId())
			.mealDate(r.mealDate())
			.mealType(mealType)
			.corner(corner)      // 항상 NOT NULL(빈 문자열 포함)로 저장
			.itemsText(itemsText)
			.versionWeek(r.versionWeek())
			.hashBody(r.hashBody())
			.build());
		return Result.SAVED;
	}

	/**
	 * 최신 주차 이외의 메뉴를 삭제한다.
	 */
	@Transactional
	public int deleteOtherWeeks(LocalDate latestWeek) {
		return menuRepo.deleteByVersionWeekNot(latestWeek);
	}
}
