package com.YOGIITSU.service;

import com.YOGIITSU.entity.CafeteriaMenu;
import com.YOGIITSU.repository.CafeteriaMenuRepository;
import com.YOGIITSU.repository.CafeteriaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 학식 동기화의 트랜잭션 동작 검증 (H2 인메모리, MySQL 모드)
 * 테스트 자체의 트랜잭션은 끄고, 서비스의 실제 트랜잭션 경계를 그대로 검증한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CafeteriaSyncService.class, CafeteriaMenuWriter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = {
	"spring.datasource.url=jdbc:h2:mem:cafesync;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"spring.datasource.driver-class-name=org.h2.Driver",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.database-platform=org.hibernate.dialect.H2Dialect"
})
class CafeteriaSyncServiceTest {

	private static final LocalDate THIS_WEEK = LocalDate.of(2026, 12, 21);
	private static final LocalDate LAST_WEEK = THIS_WEEK.minusWeeks(1);

	@Autowired
	private CafeteriaSyncService syncService;

	@Autowired
	private CafeteriaMenuRepository menuRepository;

	@Autowired
	private CafeteriaRepository cafeteriaRepository;

	@MockitoBean
	private BuildingLookupService buildingLookup;

	@BeforeEach
	void setUp() {
		menuRepository.deleteAll();
		cafeteriaRepository.deleteAll();
		when(buildingLookup.findBuildingIdByName(anyString())).thenReturn(Optional.of(1L));
	}

	private CafeteriaCrawler.ParsedRow row(LocalDate date, String mealType, String corner, String items,
		LocalDate week) {
		return new CafeteriaCrawler.ParsedRow("종합강의동", "학생식당", date, mealType, corner, items, week,
			Integer.toHexString((date + mealType + corner + items).hashCode()));
	}

	@Test
	@DisplayName("한_행의_DB_오류가_나머지_행의_저장을_롤백하지_않음")
	void rowLevelDbError_doesNotRollbackOtherRows() {
		String tooLongCorner = "가".repeat(200); // corner 컬럼 길이(120) 초과 → DB 오류

		assertThatCode(() -> syncService.sync(List.of(
			row(THIS_WEEK, "중식", "한식", "제육볶음", THIS_WEEK),
			row(THIS_WEEK, "중식", tooLongCorner, "돈까스", THIS_WEEK),
			row(THIS_WEEK.plusDays(1), "중식", "한식", "비빔밥", THIS_WEEK)
		))).doesNotThrowAnyException();

		assertThat(menuRepository.findAll())
			.extracting(CafeteriaMenu::getItemsText)
			.containsExactlyInAnyOrder("제육볶음", "비빔밥");
	}

	@Test
	@DisplayName("동기화_후_이전_주차_데이터_정리")
	void oldWeeksAreDeletedAfterSync() {
		syncService.sync(List.of(row(LAST_WEEK, "중식", "한식", "지난주 메뉴", LAST_WEEK)));

		syncService.sync(List.of(row(THIS_WEEK, "중식", "한식", "이번주 메뉴", THIS_WEEK)));

		assertThat(menuRepository.findAll())
			.extracting(CafeteriaMenu::getItemsText)
			.containsExactly("이번주 메뉴");
	}

	@Test
	@DisplayName("같은_메뉴_재동기화시_중복_저장하지_않고_변경분만_갱신")
	void resyncUpdatesInsteadOfDuplicating() {
		syncService.sync(List.of(row(THIS_WEEK, "중식", "한식", "제육볶음", THIS_WEEK)));
		syncService.sync(List.of(row(THIS_WEEK, "중식", "한식", "제육볶음 (변경)", THIS_WEEK)));

		assertThat(menuRepository.findAll())
			.extracting(CafeteriaMenu::getItemsText)
			.containsExactly("제육볶음 (변경)");
	}

	@Test
	@DisplayName("모든_행이_실패하면_기존_메뉴를_삭제하지_않음")
	void allRowsFailed_keepsExistingMenus() {
		syncService.sync(List.of(row(LAST_WEEK, "중식", "한식", "지난주 메뉴", LAST_WEEK)));

		assertThatCode(() -> syncService.sync(
			List.of(row(THIS_WEEK, "중식", "가".repeat(200), "돈까스", THIS_WEEK))))
			.doesNotThrowAnyException();

		assertThat(menuRepository.findAll())
			.extracting(CafeteriaMenu::getItemsText)
			.containsExactly("지난주 메뉴");
	}

	@Test
	@DisplayName("수집된_행이_없으면_기존_메뉴를_삭제하지_않음")
	void emptyRows_keepsExistingMenus() {
		syncService.sync(List.of(row(LAST_WEEK, "중식", "한식", "지난주 메뉴", LAST_WEEK)));

		syncService.sync(List.of());

		assertThat(menuRepository.count()).isEqualTo(1);
	}
}
