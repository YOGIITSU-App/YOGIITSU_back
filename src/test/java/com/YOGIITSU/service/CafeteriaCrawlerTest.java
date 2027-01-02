package com.YOGIITSU.service;

import com.YOGIITSU.service.CafeteriaCrawler.ParsedRow;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 학식 크롤러의 표 파싱 검증.
 * 실제 사이트에 접속하지 않는다: Jsoup.connect()를 가짜 연결로 바꿔 src/test/resources/cafeteria 의
 * 샘플 HTML을 돌려준다. 샘플은 크롤러가 읽는 구조(셀렉터, 열 배치)를 따라 만든 것이다.
 */
class CafeteriaCrawlerTest {

	private static final String URL_ACE = "https://www.suwon.ac.kr/index.html?menuno=762";
	private static final String URL_ARTS = "https://www.suwon.ac.kr/index.html?menuno=1793";
	private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);

	private final CafeteriaCrawler crawler = new CafeteriaCrawler();

	private Document acePage;
	private Document artsPage;
	private Document noTablePage;

	@BeforeEach
	void loadSamples() throws IOException {
		acePage = load("cafeteria/suwon-menuno-762.html");
		artsPage = load("cafeteria/suwon-menuno-1793.html");
		noTablePage = load("cafeteria/no-menu-table.html");
	}

	@AfterEach
	void clearInterruptFlag() {
		Thread.interrupted();
	}

	private Document load(String resource) throws IOException {
		try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
			assertThat(in).as("테스트 리소스 %s", resource).isNotNull();
			return Jsoup.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		}
	}

	private Connection returning(Document page) throws IOException {
		Connection connection = mock(Connection.class, RETURNS_SELF);
		when(connection.get()).thenReturn(page);
		return connection;
	}

	/** 두 URL의 연결을 가짜로 바꾼 상태에서 한 주치를 수집한다. */
	private List<ParsedRow> crawl(Connection ace, Connection arts) {
		try (MockedStatic<Jsoup> jsoup = mockStatic(Jsoup.class)) {
			jsoup.when(() -> Jsoup.parse(anyString())).thenCallRealMethod();
			jsoup.when(() -> Jsoup.connect(URL_ACE)).thenReturn(ace);
			jsoup.when(() -> Jsoup.connect(URL_ARTS)).thenReturn(arts);
			return crawler.fetchAll(MONDAY);
		}
	}

	/** 두 URL의 연결을 가짜로 바꾼 상태에서 한 주치를 수집하고 장소별 상태까지 돌려준다. */
	private CafeteriaCrawler.CrawlResult crawlWithStatus(Connection ace, Connection arts) {
		try (MockedStatic<Jsoup> jsoup = mockStatic(Jsoup.class)) {
			jsoup.when(() -> Jsoup.parse(anyString())).thenCallRealMethod();
			jsoup.when(() -> Jsoup.connect(URL_ACE)).thenReturn(ace);
			jsoup.when(() -> Jsoup.connect(URL_ARTS)).thenReturn(arts);
			return crawler.crawl(MONDAY);
		}
	}

	private List<ParsedRow> crawlSamples() throws IOException {
		return crawl(returning(acePage), returning(artsPage));
	}

	private static List<ParsedRow> of(List<ParsedRow> rows, String building, String place) {
		return rows.stream()
			.filter(r -> r.building().equals(building) && r.placeName().equals(place))
			.toList();
	}

	@Test
	@DisplayName("학생식당_표에서_식사구분_코너_요일별_메뉴를_읽음")
	void parsesStudentCafeteriaTable() throws IOException {
		List<ParsedRow> rows = of(crawlSamples(), "ACE교육관", "학생식당");

		assertThat(rows)
			.extracting(ParsedRow::mealType, ParsedRow::corner, ParsedRow::mealDate)
			.containsExactly(
				tuple("중식", "Little Kitchen", MONDAY),
				tuple("중식", "Little Kitchen", MONDAY.plusDays(1)),
				tuple("중식", "CLOSED", MONDAY.plusDays(3)),
				tuple("중식", "Little Kitchen", MONDAY.plusDays(4)),
				tuple("중식", "Noodle", MONDAY),
				tuple("중식", "Noodle", MONDAY.plusDays(1)),
				tuple("중식", "Noodle", MONDAY.plusDays(2)),
				tuple("중식", "Noodle", MONDAY.plusDays(4)),
				tuple("석식", "Little Kitchen", MONDAY)
			);
	}

	@Test
	@DisplayName("메뉴_칸의_br과_p_태그는_제거되고_음식_이름만_남음")
	void stripsHtmlFromMenuCells() throws IOException {
		List<ParsedRow> rows = of(crawlSamples(), "ACE교육관", "학생식당");

		ParsedRow monday = rows.get(0);
		assertThat(monday.itemsText()).contains("제육덮밥", "미소국", "배추김치").doesNotContain("<", ">");

		ParsedRow tuesday = rows.get(1);
		assertThat(tuesday.itemsText()).contains("돈까스", "크림스프").doesNotContain("<", ">");
	}

	@Test
	@DisplayName("br과_p로_나뉜_메뉴는_줄바꿈으로_구분해_저장")
	void keepsLineBreaksBetweenDishes() throws IOException {
		List<ParsedRow> rows = of(crawlSamples(), "ACE교육관", "학생식당");

		assertThat(rows.get(0).itemsText()).isEqualTo("제육덮밥\n미소국\n배추김치");
		assertThat(rows.get(1).itemsText()).isEqualTo("돈까스\n크림스프");
	}

	@Test
	@DisplayName("실제_학교_페이지의_교직원식당_메뉴를_음식별로_나눠_읽음")
	void parsesActualPage() throws IOException {
		Document actual = load("cafeteria/suwon-menuno-762-actual.html");
		List<ParsedRow> all = crawl(returning(actual), returning(noTablePage));

		// 학생식당 표는 방학 중이라 비어 있다.
		assertThat(of(all, "ACE교육관", "학생식당")).isEmpty();

		List<ParsedRow> rows = of(all, "ACE교육관", "교직원식당");
		assertThat(rows).hasSize(5).allMatch(r -> r.mealType().equals("중식") && r.corner() == null);
		assertThat(rows).extracting(ParsedRow::mealDate)
			.containsExactly(MONDAY, MONDAY.plusDays(1), MONDAY.plusDays(2), MONDAY.plusDays(3), MONDAY.plusDays(4));
		assertThat(rows.get(0).itemsText().split("\n")).containsExactly(
			"제육고추장불고기", "다코야끼", "연두부*양념장", "천사채무침", "도라지무생채",
			"미역국", "흑미밥/백미밥", "건강샐러드", "김치2종", "후식차");
		assertThat(rows.get(3).itemsText()).contains("(브로콜리&컬리플라워)*초고추장");
		assertThat(rows.get(4).itemsText()).isEqualTo("새해 복 많이 받으세요!!! (신정휴무)");
	}

	@Test
	@DisplayName("기호만_있는_칸은_메뉴로도_코너로도_쓰지_않음")
	void placeholderCellsAreIgnored() throws IOException {
		Document page = load("cafeteria/placeholder-cells.html");
		List<ParsedRow> rows = of(crawl(returning(page), returning(noTablePage)), "ACE교육관", "학생식당");

		assertThat(rows)
			.extracting(ParsedRow::mealType, ParsedRow::corner, ParsedRow::mealDate, ParsedRow::itemsText)
			.containsExactly(
				tuple("중식", "Little Kitchen", MONDAY, "제육덮밥\n미소국"),
				tuple("중식", "Little Kitchen", MONDAY.plusDays(3), "돈까스"),
				// 코너 칸의 "-"는 코너 이름이 아니므로 직전 코너를 그대로 쓴다.
				tuple("석식", "Little Kitchen", MONDAY, "김치찌개\n계란말이")
			);
	}

	@Test
	@DisplayName("주말에_다음_주를_요청해도_페이지에_게시된_주차의_날짜로_저장")
	void usesPostedWeekInsteadOfRequestedWeek() throws IOException {
		Connection ace = returning(load("cafeteria/suwon-menuno-762-actual.html"));
		Connection arts = returning(noTablePage);
		List<ParsedRow> rows;
		try (MockedStatic<Jsoup> jsoup = mockStatic(Jsoup.class)) {
			jsoup.when(() -> Jsoup.parse(anyString())).thenCallRealMethod();
			jsoup.when(() -> Jsoup.connect(URL_ACE)).thenReturn(ace);
			jsoup.when(() -> Jsoup.connect(URL_ARTS)).thenReturn(arts);
			// 토요일(2027-01-02)에는 다음 주(2027-01-04)를 요청하지만, 페이지에는 아직 12-28 주 메뉴가 게시되어 있다.
			rows = crawler.fetchAll(MONDAY.plusWeeks(1));
		}

		List<ParsedRow> staff = of(rows, "ACE교육관", "교직원식당");
		assertThat(staff).hasSize(5).allMatch(r -> r.versionWeek().equals(MONDAY));
		assertThat(staff.get(4).mealDate()).isEqualTo(LocalDate.of(2027, 1, 1));
		assertThat(staff.get(4).itemsText()).contains("신정휴무");
	}

	@Test
	@DisplayName("게시_기간을_찾지_못한_장소는_저장하지_않음")
	void skipsPlaceWithoutPostedPeriod() throws IOException {
		Document page = load("cafeteria/no-posted-period.html");

		List<ParsedRow> rows = crawl(returning(page), returning(artsPage));

		assertThat(of(rows, "ACE교육관", "학생식당")).isEmpty();
		assertThat(of(rows, "문화예술융합대학", "학생식당")).isNotEmpty();
	}

	@Test
	@DisplayName("게시_기간이_여러_개면_각_표_바로_앞의_기간을_사용")
	void usesPeriodClosestBeforeEachTable() throws IOException {
		Document page = load("cafeteria/two-posted-periods.html");

		List<ParsedRow> rows = crawl(returning(page), returning(noTablePage));

		assertThat(of(rows, "ACE교육관", "학생식당")).singleElement()
			.satisfies(r -> assertThat(r.mealDate()).isEqualTo(LocalDate.of(2026, 12, 21)));
		assertThat(of(rows, "ACE교육관", "교직원식당")).singleElement()
			.satisfies(r -> assertThat(r.mealDate()).isEqualTo(LocalDate.of(2027, 1, 4)));
	}

	@Test
	@DisplayName("rowspan으로_구분_칸이_빠진_행은_직전_식사구분을_이어받음")
	void rowspanRowInheritsMealType() throws IOException {
		List<ParsedRow> noodle = of(crawlSamples(), "ACE교육관", "학생식당").stream()
			.filter(r -> "Noodle".equals(r.corner()))
			.toList();

		assertThat(noodle).hasSize(4).allMatch(r -> r.mealType().equals("중식"));
		assertThat(noodle).extracting(ParsedRow::itemsText)
			.containsExactly("잔치국수", "짜장면", "우동", "쌀국수");
	}

	@Test
	@DisplayName("빈_칸과_공백만_있는_칸은_건너뛰고_요일은_밀리지_않음")
	void skipsBlankCellsWithoutShiftingDays() throws IOException {
		List<ParsedRow> rows = of(crawlSamples(), "ACE교육관", "학생식당");

		// Little Kitchen 수요일(빈 칸), Noodle 목요일(공백)은 행이 만들어지지 않는다
		assertThat(rows).noneMatch(r ->
			"Little Kitchen".equals(r.corner()) && r.mealDate().equals(MONDAY.plusDays(2)));
		assertThat(rows).noneMatch(r ->
			"Noodle".equals(r.corner()) && r.mealDate().equals(MONDAY.plusDays(3)));
		// 빈 칸 뒤의 금요일 메뉴는 금요일 날짜로 들어간다
		assertThat(rows).anyMatch(r -> r.itemsText().equals("비빔밥")
			&& r.mealDate().equals(MONDAY.plusDays(4)));
		assertThat(rows).anyMatch(r -> r.itemsText().equals("쌀국수")
			&& r.mealDate().equals(MONDAY.plusDays(4)));
	}

	@Test
	@DisplayName("요일_칸에_영문_배너만_있으면_코너로_저장하고_메뉴_본문은_비움")
	void englishBannerInDayCellBecomesCornerOnlyRow() throws IOException {
		List<ParsedRow> banners = of(crawlSamples(), "ACE교육관", "학생식당").stream()
			.filter(r -> r.itemsText().isEmpty())
			.toList();

		assertThat(banners).hasSize(1);
		assertThat(banners.get(0).corner()).isEqualTo("CLOSED");
		assertThat(banners.get(0).mealDate()).isEqualTo(MONDAY.plusDays(3));
	}

	@Test
	@DisplayName("표_아래_안내_문구처럼_요일_칸_수가_모자란_행은_무시")
	void ignoresRowsWithTooFewCells() throws IOException {
		assertThat(crawlSamples()).noneMatch(r -> r.itemsText().contains("변경될 수 있습니다"));
	}

	@Test
	@DisplayName("thead가_없는_교직원식당_표는_구분_다음_다섯_칸을_월_금으로_읽음")
	void tableWithoutTheadFallsBackToMondayToFriday() throws IOException {
		List<ParsedRow> rows = of(crawlSamples(), "ACE교육관", "교직원식당");

		assertThat(rows)
			.extracting(ParsedRow::mealType, ParsedRow::corner, ParsedRow::mealDate)
			.containsExactly(
				tuple("중식", null, MONDAY),
				tuple("중식", null, MONDAY.plusDays(1)),
				tuple("중식", null, MONDAY.plusDays(2)),
				tuple("중식", null, MONDAY.plusDays(3)),
				tuple("중식", null, MONDAY.plusDays(4))
			);
		assertThat(rows.get(2).itemsText()).isEqualTo("카레라이스");
		assertThat(rows.get(0).itemsText()).contains("백미밥", "된장국");
	}

	@Test
	@DisplayName("thead가_두_줄이면_마지막_줄의_요일_헤더를_사용하고_선택식_공통찬_표시는_본문에_남김")
	void usesLastHeaderRowAndKeepsChoiceCommonTags() throws IOException {
		List<ParsedRow> rows = of(crawlSamples(), "문화예술융합대학", "학생식당");

		assertThat(rows).extracting(ParsedRow::mealDate)
			.containsExactly(MONDAY, MONDAY.plusDays(2));
		assertThat(rows).allMatch(r -> r.mealType().equals("중식") && r.corner() == null);
		assertThat(rows.get(0).itemsText())
			.contains("(선택식)", "돈까스", "(공통찬)", "쌀밥", "김치");
		assertThat(rows.get(0).itemsText().indexOf("(선택식)"))
			.isLessThan(rows.get(0).itemsText().indexOf("(공통찬)"));
		assertThat(rows.get(1).itemsText()).contains("치킨마요덮밥", "우동국물");
	}

	@Test
	@DisplayName("모든_행에_수집_주차와_본문_해시가_들어감")
	void everyRowHasVersionWeekAndHash() throws IOException {
		List<ParsedRow> rows = crawlSamples();

		assertThat(rows).hasSize(9 + 5 + 2);
		assertThat(rows).allMatch(r -> r.versionWeek().equals(MONDAY));
		assertThat(rows).allMatch(r -> r.hashBody().matches("[0-9a-f]{40}"));

		// 본문이 다르면 해시도 다르다
		ParsedRow noodleMonday = rows.stream().filter(r -> r.itemsText().equals("잔치국수")).findFirst().orElseThrow();
		ParsedRow noodleTuesday = rows.stream().filter(r -> r.itemsText().equals("짜장면")).findFirst().orElseThrow();
		assertThat(noodleMonday.hashBody()).isNotEqualTo(noodleTuesday.hashBody());
	}

	@Test
	@DisplayName("같은_페이지를_다시_수집하면_같은_해시가_나옴")
	void hashIsStableAcrossRuns() throws IOException {
		List<String> first = crawlSamples().stream().map(ParsedRow::hashBody).toList();
		List<String> second = crawlSamples().stream().map(ParsedRow::hashBody).toList();

		assertThat(second).isEqualTo(first);
	}

	@Test
	@DisplayName("식단_표가_없는_페이지는_그_장소만_0건이고_다른_장소는_수집")
	void pageWithoutTableYieldsNoRowsForThatPlaceOnly() throws IOException {
		List<ParsedRow> rows = crawl(returning(acePage), returning(noTablePage));

		assertThat(of(rows, "문화예술융합대학", "학생식당")).isEmpty();
		assertThat(of(rows, "ACE교육관", "학생식당")).hasSize(9);
		assertThat(of(rows, "ACE교육관", "교직원식당")).hasSize(5);
	}

	@Test
	@DisplayName("접속이_한_번_실패해도_재시도해서_수집")
	void retriesAfterTransientFailure() throws IOException {
		Connection flaky = mock(Connection.class, RETURNS_SELF);
		when(flaky.get())
			.thenThrow(new IOException("timeout"))
			.thenReturn(artsPage);

		List<ParsedRow> rows = crawl(returning(acePage), flaky);

		assertThat(of(rows, "문화예술융합대학", "학생식당")).hasSize(2);
		verify(flaky, times(2)).get();
	}

	@Test
	@DisplayName("세_번_모두_실패한_장소는_건너뛰고_나머지_장소는_수집")
	void givesUpAfterThreeFailuresButKeepsOtherPlaces() throws IOException {
		Connection down = mock(Connection.class, RETURNS_SELF);
		when(down.get()).thenThrow(new IOException("connection refused"));

		List<ParsedRow> rows = crawl(returning(acePage), down);

		assertThat(of(rows, "문화예술융합대학", "학생식당")).isEmpty();
		assertThat(rows).hasSize(9 + 5);
		verify(down, times(3)).get();
	}

	@Test
	@DisplayName("재시도_대기_중_인터럽트되면_그_장소의_재시도를_멈춤")
	void stopsRetryingWhenInterrupted() throws IOException {
		Connection down = mock(Connection.class, RETURNS_SELF);
		when(down.get()).thenAnswer(inv -> {
			Thread.currentThread().interrupt(); // 재시도 대기(sleep)가 즉시 깨어나도록
			throw new IOException("connection refused");
		});

		List<ParsedRow> rows = crawl(returning(acePage), down);

		assertThat(rows).hasSize(9 + 5);
		verify(down, times(1)).get();
		assertThat(Thread.currentThread().isInterrupted()).isTrue();
	}

	@Test
	@DisplayName("어느_요일이든_그_주의_월요일을_반환")
	void mondayOf_returnsMondayOfSameWeek() {
		assertThat(CafeteriaCrawler.mondayOf(LocalDate.of(2026, 12, 28))).isEqualTo(MONDAY); // 월
		assertThat(CafeteriaCrawler.mondayOf(LocalDate.of(2026, 12, 30))).isEqualTo(MONDAY); // 수
		assertThat(CafeteriaCrawler.mondayOf(LocalDate.of(2027, 1, 3))).isEqualTo(MONDAY);   // 일
	}

	@Test
	@DisplayName("학교가_메뉴를_내린_빈_식단표는_미게시로_분류하고_알림_대상이_아님")
	void emptyTablesAreNotPosted() throws IOException {
		// 2027-01-03 실제 페이지: 게시 기간과 식단표가 모두 비어 있다. 문화예술융합대학은 페이지 중단(#366)
		Document empty = load("cafeteria/suwon-menuno-762-empty.html");

		CafeteriaCrawler.CrawlResult result = crawlWithStatus(returning(empty), returning(noTablePage));

		assertThat(result.rows()).isEmpty();
		assertThat(result.statuses()).containsExactly(
			entry("ACE교육관-학생식당", CafeteriaCrawler.PlaceStatus.NOT_POSTED),
			entry("ACE교육관-교직원식당", CafeteriaCrawler.PlaceStatus.NOT_POSTED),
			entry("문화예술융합대학-학생식당", CafeteriaCrawler.PlaceStatus.STRUCTURE_CHANGED));
		assertThat(result.allPlacesBroken()).isFalse();
	}

	@Test
	@DisplayName("식단표가_없는_페이지만_있으면_모든_장소가_구조_변경")
	void missingTablesAreStructureChanged() throws IOException {
		CafeteriaCrawler.CrawlResult result = crawlWithStatus(returning(noTablePage), returning(noTablePage));

		assertThat(result.statuses().values()).containsOnly(CafeteriaCrawler.PlaceStatus.STRUCTURE_CHANGED);
		assertThat(result.allPlacesBroken()).isTrue();
	}

	@Test
	@DisplayName("메뉴는_있는데_게시_기간을_읽지_못하면_구조_변경")
	void menuWithoutPostedPeriodIsStructureChanged() throws IOException {
		Document page = load("cafeteria/no-posted-period.html");

		CafeteriaCrawler.CrawlResult result = crawlWithStatus(returning(page), returning(artsPage));

		assertThat(result.statuses())
			.containsEntry("ACE교육관-학생식당", CafeteriaCrawler.PlaceStatus.STRUCTURE_CHANGED)
			.containsEntry("문화예술융합대학-학생식당", CafeteriaCrawler.PlaceStatus.COLLECTED);
		assertThat(result.allPlacesBroken()).isFalse();
	}

	@Test
	@DisplayName("정상_페이지는_수집됨으로_분류")
	void actualPageIsCollected() throws IOException {
		Document actual = load("cafeteria/suwon-menuno-762-actual.html");

		CafeteriaCrawler.CrawlResult result = crawlWithStatus(returning(actual), returning(artsPage));

		assertThat(result.statuses())
			.containsEntry("ACE교육관-학생식당", CafeteriaCrawler.PlaceStatus.NOT_POSTED)
			.containsEntry("ACE교육관-교직원식당", CafeteriaCrawler.PlaceStatus.COLLECTED)
			.containsEntry("문화예술융합대학-학생식당", CafeteriaCrawler.PlaceStatus.COLLECTED);
	}

	@Test
	@DisplayName("세_번_모두_접속에_실패한_장소는_접속_실패로_분류")
	void fetchFailureIsReported() throws IOException {
		Connection failing = mock(Connection.class, RETURNS_SELF);
		when(failing.get()).thenThrow(new IOException("timeout"));

		CafeteriaCrawler.CrawlResult result = crawlWithStatus(failing, returning(artsPage));

		assertThat(result.statuses())
			.containsEntry("ACE교육관-학생식당", CafeteriaCrawler.PlaceStatus.FETCH_FAILED)
			.containsEntry("ACE교육관-교직원식당", CafeteriaCrawler.PlaceStatus.FETCH_FAILED)
			.containsEntry("문화예술융합대학-학생식당", CafeteriaCrawler.PlaceStatus.COLLECTED);
	}
}
