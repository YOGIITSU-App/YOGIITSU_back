package com.YOGIITSU.service;

import com.YOGIITSU.dto.ResponseDto.WeeklyCafeteriaResponseDto;
import com.YOGIITSU.dto.ResponseDto.WeeklyCafeteriaResponseDto.CafeteriaMenuWithIndexDto;
import com.YOGIITSU.entity.Cafeteria;
import com.YOGIITSU.entity.CafeteriaMenu;
import com.YOGIITSU.exception.building.BuildingNotFoundException;
import com.YOGIITSU.exception.validation.InvalidArgumentException;
import com.YOGIITSU.repository.CafeteriaMenuRepository;
import com.YOGIITSU.repository.CafeteriaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 주간 학식 조회(CafeteriaQueryService.getWeeklyByBuilding) 검증
 */
@ExtendWith(MockitoExtension.class)
class CafeteriaQueryServiceTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final Long BUILDING_ID = 3L;
	private static final Long CAFETERIA_ID = 10L;

	@Mock
	private CafeteriaRepository cafeteriaRepo;

	@Mock
	private CafeteriaMenuRepository menuRepo;

	@Mock
	private BuildingLookupService buildingLookup;

	@InjectMocks
	private CafeteriaQueryService service;

	private LocalDate today;
	private LocalDate monday; // 조회 대상 주의 월요일 (토/일에는 다음 주)

	@BeforeEach
	void setUp() {
		today = LocalDate.now(KST);
		monday = today.with(DayOfWeek.MONDAY);
		if (today.getDayOfWeek() == DayOfWeek.SATURDAY || today.getDayOfWeek() == DayOfWeek.SUNDAY) {
			monday = monday.plusWeeks(1);
		}
	}

	private void givenBuilding(String name) {
		when(buildingLookup.findBuildingNameById(BUILDING_ID)).thenReturn(Optional.of(name));
	}

	private void givenCafeteria(String name) {
		when(cafeteriaRepo.findByBuildingId(BUILDING_ID)).thenReturn(List.of(
			Cafeteria.builder().id(CAFETERIA_ID).buildingId(BUILDING_ID).name(name).build()));
	}

	private void givenMenus(CafeteriaMenu... menus) {
		when(menuRepo.findByCafeteriaIdInAndMealDateBetweenOrderByMealDateAscMealTypeAscCornerAsc(
			anyList(), any(), any())).thenReturn(List.of(menus));
	}

	private CafeteriaMenu menu(int dayOffset, String mealType, String corner, String itemsText) {
		return CafeteriaMenu.builder()
			.cafeteriaId(CAFETERIA_ID)
			.mealDate(monday.plusDays(dayOffset))
			.mealType(mealType)
			.corner(corner)
			.itemsText(itemsText)
			.versionWeek(monday)
			.hashBody("hash")
			.build();
	}

	private static List<CafeteriaMenuWithIndexDto> ofDay(WeeklyCafeteriaResponseDto res, int dayIndex) {
		return res.getMenus().stream().filter(m -> m.getDayIndex() == dayIndex).toList();
	}

	@Test
	@DisplayName("buildingId가_null이거나_0_이하면_예외")
	void invalidBuildingId_throws() {
		assertThatThrownBy(() -> service.getWeeklyByBuilding(null))
			.isInstanceOf(InvalidArgumentException.class);
		assertThatThrownBy(() -> service.getWeeklyByBuilding(0L))
			.isInstanceOf(InvalidArgumentException.class);
		assertThatThrownBy(() -> service.getWeeklyByBuilding(-1L))
			.isInstanceOf(InvalidArgumentException.class);

		verifyNoInteractions(buildingLookup, cafeteriaRepo, menuRepo);
	}

	@Test
	@DisplayName("존재하지_않는_건물이면_예외")
	void unknownBuilding_throws() {
		when(buildingLookup.findBuildingNameById(BUILDING_ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.getWeeklyByBuilding(BUILDING_ID))
			.isInstanceOf(BuildingNotFoundException.class);

		verifyNoInteractions(cafeteriaRepo, menuRepo);
	}

	@Test
	@DisplayName("건물에_식당이_없으면_메뉴_조회_없이_7일치_빈_항목을_반환")
	void buildingWithoutCafeteria_returnsSevenEmptyDays() {
		givenBuilding("미래혁신관");
		when(cafeteriaRepo.findByBuildingId(BUILDING_ID)).thenReturn(List.of());

		WeeklyCafeteriaResponseDto res = service.getWeeklyByBuilding(BUILDING_ID);

		verifyNoInteractions(menuRepo);
		assertThat(res.getMenus()).hasSize(7);
		assertThat(res.getMenus()).extracting(CafeteriaMenuWithIndexDto::getDayIndex)
			.containsExactly(0, 1, 2, 3, 4, 5, 6);
		assertThat(res.getMenus()).allSatisfy(m -> {
			assertThat(m.getItems()).isEmpty();
			assertThat(m.getItemsChoice()).isEmpty();
			assertThat(m.getItemsCommon()).isEmpty();
			assertThat(m.getPlace()).isNull();
			assertThat(m.getBuildingName()).isEqualTo("미래혁신관");
			assertThat(m.getMealDate()).isEqualTo(monday.plusDays(m.getDayIndex()));
		});
	}

	@Test
	@DisplayName("응답_메타는_조회_주의_월요일_기준이고_주말에는_다음_주를_가리킴")
	void responseMeta_isBasedOnTargetWeek() {
		givenBuilding("미래혁신관");
		when(cafeteriaRepo.findByBuildingId(BUILDING_ID)).thenReturn(List.of());

		WeeklyCafeteriaResponseDto res = service.getWeeklyByBuilding(BUILDING_ID);

		assertThat(res.getTz()).isEqualTo("Asia/Seoul");
		assertThat(res.getWeekStart()).isEqualTo(monday.toString());
		assertThat(res.getIndexToDate()).hasSize(7)
			.containsEntry("0", monday.toString())
			.containsEntry("6", monday.plusDays(6).toString());

		boolean weekend = today.getDayOfWeek() == DayOfWeek.SATURDAY
			|| today.getDayOfWeek() == DayOfWeek.SUNDAY;
		// 주말에는 다음 주 식단을 보여 주므로 오늘은 그 주에 속하지 않는다(-1)
		int expectedTodayIndex = weekend ? -1 : today.getDayOfWeek().getValue() - 1;
		assertThat(res.getTodayIndex()).isEqualTo(expectedTodayIndex);
	}

	@Test
	@DisplayName("메뉴가_있으면_월요일부터_금요일까지_조회하고_음식_단위로_나눠_반환")
	void menusAreSplitIntoDishes() {
		givenBuilding("ACE교육관");
		givenCafeteria("학생식당");
		givenMenus(
			menu(0, "중식", "Little Kitchen", "제육덮밥, 미소국\n- 배추김치"),
			menu(2, "중식", "", "\"돈까스\"·크림스프 | 샐러드")
		);

		WeeklyCafeteriaResponseDto res = service.getWeeklyByBuilding(BUILDING_ID);

		verify(menuRepo).findByCafeteriaIdInAndMealDateBetweenOrderByMealDateAscMealTypeAscCornerAsc(
			List.of(CAFETERIA_ID), monday, monday.plusDays(4));

		CafeteriaMenuWithIndexDto mon = ofDay(res, 0).get(0);
		assertThat(mon.getPlace()).isEqualTo("학생식당");
		assertThat(mon.getBuildingId()).isEqualTo(BUILDING_ID);
		assertThat(mon.getBuildingName()).isEqualTo("ACE교육관");
		assertThat(mon.getMealType()).isEqualTo("중식");
		assertThat(mon.getCorner()).isEqualTo("Little Kitchen");
		assertThat(mon.getDate()).isEqualTo(monday.toString());
		// 쉼표와 줄바꿈으로 나누고, 줄 앞의 불릿(-)은 뗀다
		assertThat(mon.getItems()).containsExactly("제육덮밥", "미소국", "배추김치");
		assertThat(mon.getItemsChoice()).isEmpty();
		assertThat(mon.getItemsCommon()).isEmpty();

		// 따옴표는 지우고 가운뎃점, 세로선으로도 나눈다
		assertThat(ofDay(res, 2).get(0).getItems()).containsExactly("돈까스", "크림스프", "샐러드");
	}

	@Test
	@DisplayName("메뉴가_없는_요일은_빈_항목으로_채우고_요일_순서로_정렬")
	void daysWithoutMenuAreFilledAndSorted() {
		givenBuilding("ACE교육관");
		givenCafeteria("학생식당");
		givenMenus(
			menu(3, "중식", "", "비빔밥"),
			menu(0, "중식", "", "김치찌개"),
			menu(0, "석식", "", "순두부찌개")
		);

		WeeklyCafeteriaResponseDto res = service.getWeeklyByBuilding(BUILDING_ID);

		// 월 2건 + 목 1건 + 나머지 5일의 빈 항목
		assertThat(res.getMenus()).extracting(CafeteriaMenuWithIndexDto::getDayIndex)
			.containsExactly(0, 0, 1, 2, 3, 4, 5, 6);
		assertThat(ofDay(res, 0)).extracting(CafeteriaMenuWithIndexDto::getMealType)
			.containsExactlyInAnyOrder("중식", "석식");
		assertThat(ofDay(res, 1).get(0).getItems()).isEmpty();
		assertThat(ofDay(res, 1).get(0).getPlace()).isNull();
		assertThat(ofDay(res, 3).get(0).getItems()).containsExactly("비빔밥");
	}

	@Test
	@DisplayName("본문이_비었거나_준비중인_메뉴는_제외하고_그_날은_빈_항목으로_반환")
	void placeholderMenusAreExcluded() {
		givenBuilding("ACE교육관");
		givenCafeteria("학생식당");
		givenMenus(
			menu(0, "중식", "", "메뉴 준비 중"),
			menu(1, "중식", "", "준비중"),
			menu(2, "중식", "", " - "),
			menu(3, "중식", "CLOSED", ""),
			menu(4, "중식", "", "카레라이스")
		);

		WeeklyCafeteriaResponseDto res = service.getWeeklyByBuilding(BUILDING_ID);

		assertThat(res.getMenus()).hasSize(7);
		for (int day = 0; day <= 3; day++) {
			CafeteriaMenuWithIndexDto empty = ofDay(res, day).get(0);
			assertThat(empty.getItems()).as("dayIndex=%d", day).isEmpty();
			assertThat(empty.getMealType()).isNull();
		}
		assertThat(ofDay(res, 4).get(0).getItems()).containsExactly("카레라이스");
	}

	@Test
	@DisplayName("문화예술융합대학_학생식당은_선택식과_공통찬을_나눠서_반환")
	void artsStudentCafeteria_splitsChoiceAndCommon() {
		givenBuilding("문화예술융합대학");
		givenCafeteria("학생식당");
		givenMenus(
			// 줄이 나뉜 형태
			menu(0, "중식", "", "(선택식)\n돈까스, 제육볶음\n(공통찬)\n쌀밥·김치"),
			// 한 줄에 표시가 섞인 형태
			menu(1, "중식", "", "(선택식) 치킨마요덮밥 (공통찬) 우동국물, 단무지"),
			// 표시 없이 시작하면 첫 표시 전까지는 선택식
			menu(2, "중식", "", "비빔밥\n(공통찬)\n미역국\n미역국")
		);

		WeeklyCafeteriaResponseDto res = service.getWeeklyByBuilding(BUILDING_ID);

		CafeteriaMenuWithIndexDto mon = ofDay(res, 0).get(0);
		assertThat(mon.getItemsChoice()).containsExactly("돈까스", "제육볶음");
		assertThat(mon.getItemsCommon()).containsExactly("쌀밥", "김치");
		assertThat(mon.getItems()).containsExactly("돈까스", "제육볶음", "쌀밥", "김치");

		CafeteriaMenuWithIndexDto tue = ofDay(res, 1).get(0);
		assertThat(tue.getItemsChoice()).containsExactly("치킨마요덮밥");
		assertThat(tue.getItemsCommon()).containsExactly("우동국물", "단무지");

		CafeteriaMenuWithIndexDto wed = ofDay(res, 2).get(0);
		assertThat(wed.getItemsChoice()).containsExactly("비빔밥");
		assertThat(wed.getItemsCommon()).containsExactly("미역국"); // 같은 줄 중복 제거
	}

	@Test
	@DisplayName("선택식_공통찬_분리는_문화예술융합대학_학생식당에만_적용")
	void choiceCommonSplit_onlyForArtsStudentCafeteria() {
		givenBuilding("ACE교육관");
		givenCafeteria("학생식당");
		givenMenus(menu(0, "중식", "", "(선택식)\n돈까스\n(공통찬)\n쌀밥"));

		WeeklyCafeteriaResponseDto res = service.getWeeklyByBuilding(BUILDING_ID);

		CafeteriaMenuWithIndexDto mon = ofDay(res, 0).get(0);
		assertThat(mon.getItemsChoice()).isEmpty();
		assertThat(mon.getItemsCommon()).isEmpty();
		assertThat(mon.getItems()).containsExactly("(선택식)", "돈까스", "(공통찬)", "쌀밥");
	}

	@Test
	@DisplayName("문화예술융합대학_학생식당이라도_표시가_없으면_분리하지_않음")
	void artsStudentCafeteria_withoutTags_isNotSplit() {
		givenBuilding("문화예술융합대학");
		givenCafeteria("학생식당");
		givenMenus(menu(0, "중식", "", "돈까스\n쌀밥"));

		WeeklyCafeteriaResponseDto res = service.getWeeklyByBuilding(BUILDING_ID);

		CafeteriaMenuWithIndexDto mon = ofDay(res, 0).get(0);
		assertThat(mon.getItems()).containsExactly("돈까스", "쌀밥");
		assertThat(mon.getItemsChoice()).isEmpty();
		assertThat(mon.getItemsCommon()).isEmpty();
	}
}
