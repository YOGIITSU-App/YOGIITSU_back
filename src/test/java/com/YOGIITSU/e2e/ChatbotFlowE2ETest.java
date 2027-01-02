package com.YOGIITSU.e2e;

import com.YOGIITSU.entity.Building;
import com.YOGIITSU.entity.BuildingFacility;
import com.YOGIITSU.entity.Cafeteria;
import com.YOGIITSU.entity.CafeteriaMenu;
import com.YOGIITSU.entity.Department;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.entity.Notice;
import com.YOGIITSU.enums.FacilityDetailType;
import com.YOGIITSU.repository.BuildingFacilityRepository;
import com.YOGIITSU.repository.BuildingRepository;
import com.YOGIITSU.repository.CafeteriaMenuRepository;
import com.YOGIITSU.repository.CafeteriaRepository;
import com.YOGIITSU.repository.DepartmentRepository;
import com.YOGIITSU.repository.MemberRepository;
import com.YOGIITSU.repository.NoticeRepository;
import com.YOGIITSU.scheduler.CafeteriaScheduler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * 선택형 챗봇 E2E 테스트
 * 실제 JPA 조회(H2)로 처음 화면부터 모든 선택지를 따라가며 응답을 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=jdbc:h2:mem:chatbot;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"spring.datasource.driver-class-name=org.h2.Driver",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
	"spring.security.oauth2.client.registration.google.client-id=test-google-client",
	"spring.mail.host=localhost",
	"spring.mail.port=2525",
	"spring.mail.username=test@gmail.com",
	"spring.mail.password=test",
	"MAIL_HOST=localhost",
	"MAIL_PORT=2525",
	"MAIL_USERNAME=test@gmail.com",
	"GMAIL_APP_PASSWORD=test",
	"jwt.secret=ZTJlLXRlc3Qtc2VjcmV0LWtleS1mb3ItaHMyNTYtc2lnbmluZy0zMmJ5dGVzLW1pbmltdW0=",
	"jwt.access-token-expiry=3600000",
	"jwt.refresh-token-expiry=86400000",
	"SWAGGER_SERVER_URL=http://localhost",
	"cors.allowed-origin=http://localhost",
	"apple.client-id=test",
	"apple.team-id=test",
	"apple.key-id=test",
	"apple.private-key-content=test",
	"firebase.service-account-path="
})
class ChatbotFlowE2ETest {

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private BuildingRepository buildingRepository;
	@Autowired
	private BuildingFacilityRepository buildingFacilityRepository;
	@Autowired
	private DepartmentRepository departmentRepository;
	@Autowired
	private CafeteriaRepository cafeteriaRepository;
	@Autowired
	private CafeteriaMenuRepository cafeteriaMenuRepository;
	@Autowired
	private NoticeRepository noticeRepository;
	@Autowired
	private MemberRepository memberRepository;

	@MockitoBean
	private CafeteriaScheduler cafeteriaScheduler;

	private Long humanitiesId;
	private Long libraryId;
	private Long koreanDeptId;
	private Long etcDeptId;
	private Long noticeId;

	@BeforeAll
	void seed() {
		Building humanities = buildingRepository.save(Building.builder().name("인문사회융합대학").build());
		Building library = buildingRepository.save(Building.builder().name("중앙도서관").build());
		humanitiesId = humanities.getId();
		libraryId = library.getId();

		buildingFacilityRepository.save(facility(humanities, "프린터기", "1F", FacilityDetailType.PRINTER));
		buildingFacilityRepository.save(facility(humanities, "편의점(CU)", "1F", FacilityDetailType.CONVENIENCE_STORE));
		buildingFacilityRepository.save(facility(library, "프린터기", "1F", FacilityDetailType.PRINTER));
		buildingFacilityRepository.save(facility(library, "프린터기", "2F", FacilityDetailType.PRINTER));
		buildingFacilityRepository.save(facility(library, "엘리베이터", "NULL", FacilityDetailType.ELEVATOR));

		koreanDeptId = departmentRepository.save(Department.builder()
			.building(humanities).collegeId(2L).collegeName("인문사회융합대학")
			.departmentName("국어국문학과").location("인문사회융합대학 1층 111호")
			.phone("031-220-2502").fax("031-222-2140").officeHours("09:00 ~ 17:30").build()).getId();
		etcDeptId = departmentRepository.save(Department.builder()
			.building(library).collegeName("중앙도서관")
			.departmentName("학술정보팀").location("중앙도서관 2층").build()).getId();

		Cafeteria cafeteria = cafeteriaRepository.save(Cafeteria.builder()
			.buildingId(humanitiesId).name("학생식당").build());
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		cafeteriaMenuRepository.save(CafeteriaMenu.builder()
			.cafeteriaId(cafeteria.getId()).mealDate(today).mealType("중식").corner("")
			.itemsText("제육덮밥\n미역국").versionWeek(today).hashBody("h").build());

		Member admin = memberRepository.save(Member.builder()
			.memberId("chatbotadmin").password("x").email("chatbotadmin@gmail.com")
			.userName("챗봇관리자").role("ADMIN").joinAt(LocalDateTime.now()).build());
		noticeId = noticeRepository.save(Notice.builder()
			.member(admin).noticeTitle("서버 점검 안내").noticeContent("가".repeat(300)).build()).getNoticeId();
	}

	private BuildingFacility facility(Building building, String name, String floor, FacilityDetailType type) {
		return BuildingFacility.builder().building(building).name(name).floor(floor).type(type).build();
	}

	private JsonNode node(String nodeId) throws Exception {
		MvcResult result = mockMvc.perform(get("/chatbot/nodes/{id}", nodeId)).andReturn();
		assertThat(result.getResponse().getStatus()).as("status of %s", nodeId).isEqualTo(200);
		return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
	}

	private Map<String, String> options(JsonNode node) {
		Map<String, String> map = new LinkedHashMap<>();
		node.get("options").forEach(o -> map.put(o.get("nodeId").asText(), o.get("label").asText()));
		return map;
	}

	@Test
	@DisplayName("처음_화면부터_모든_선택지를_따라가도_오류없이_응답")
	void crawlAllNodes() throws Exception {
		Set<String> visited = new HashSet<>();
		Deque<String> queue = new ArrayDeque<>();
		queue.add("root");
		while (!queue.isEmpty()) {
			String id = queue.poll();
			if (!visited.add(id)) {
				continue;
			}
			JsonNode node = node(id);
			assertThat(node.get("nodeId").asText()).isEqualTo(id);
			assertThat(node.get("message").asText()).as("message of %s", id).isNotBlank();
			assertThat(node.get("actions").isArray()).isTrue();
			if (!"root".equals(id)) {
				assertThat(options(node)).as("home option of %s", id).containsEntry("root", "처음으로");
			}
			queue.addAll(options(node).keySet());
		}
		assertThat(visited).contains(
			"root", "cafeteria", "cafeteria:" + humanitiesId,
			"facility", "facility:PRINTER", "building:" + libraryId,
			"dept", "college:2", "college:0", "dept:" + koreanDeptId, "dept:" + etcDeptId,
			"shuttle", "notice", "notice:" + noticeId,
			"guide", "guide:password", "guide:withdraw");
	}

	@Test
	@DisplayName("학식_오늘_메뉴_또는_메뉴없음_안내")
	void cafeteriaToday() throws Exception {
		JsonNode node = node("cafeteria:" + humanitiesId);
		DayOfWeek day = LocalDate.now(ZoneId.of("Asia/Seoul")).getDayOfWeek();
		if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
			assertThat(node.get("message").asText()).contains("등록된 메뉴가 없어요");
		} else {
			assertThat(node.get("message").asText()).contains("학생식당 · 중식", "제육덮밥, 미역국");
		}
		assertThat(node.get("actions").get(0).get("type").asText()).isEqualTo("OPEN_SCREEN");
		assertThat(node.get("actions").get(0).get("value").asText()).isEqualTo("MEAL");
		assertThat(node.get("actions").get(1).get("targetId").asLong()).isEqualTo(humanitiesId);
	}

	@Test
	@DisplayName("편의시설_등록된_종류만_표시하고_건물별로_층을_묶어_안내")
	void facilityFlow() throws Exception {
		assertThat(options(node("facility")))
			.containsEntry("facility:PRINTER", "프린터기")
			.containsEntry("facility:CONVENIENCE_STORE", "편의점")
			.doesNotContainKey("facility:GYM");

		JsonNode printers = node("facility:PRINTER");
		assertThat(printers.get("message").asText())
			.contains("프린터기가 있는 곳 (2곳)", "• 인문사회융합대학 1F", "• 중앙도서관 1F, 2F");
		assertThat(options(printers)).containsKeys("building:" + humanitiesId, "building:" + libraryId, "facility");

		// 층 값이 "NULL" 문자열로 저장된 시설은 층을 표시하지 않는다.
		assertThat(node("facility:ELEVATOR").get("message").asText())
			.contains("• 중앙도서관").doesNotContain("NULL");
		assertThat(node("building:" + libraryId).get("message").asText())
			.contains("• 엘리베이터").doesNotContain("NULL");

		JsonNode building = node("building:" + humanitiesId);
		assertThat(building.get("message").asText()).contains("편의점(CU) (1F)", "학과·사무실 1곳");
		assertThat(building.get("actions").get(0).get("type").asText()).isEqualTo("OPEN_BUILDING");
	}

	@Test
	@DisplayName("학과_안내는_값이_있는_항목만_표시하고_전화_버튼_제공")
	void departmentFlow() throws Exception {
		assertThat(options(node("dept")))
			.containsEntry("college:2", "인문사회융합대학")
			.containsEntry("college:0", "기타");
		assertThat(options(node("college:2"))).containsEntry("dept:" + koreanDeptId, "국어국문학과");

		JsonNode korean = node("dept:" + koreanDeptId);
		assertThat(korean.get("parentId").asText()).isEqualTo("college:2");
		assertThat(korean.get("message").asText())
			.contains("국어국문학과", "위치: 인문사회융합대학 1층 111호", "전화: 031-220-2502", "업무시간: 09:00 ~ 17:30");
		assertThat(korean.get("actions")).hasSize(2);
		assertThat(korean.get("actions").get(1).get("type").asText()).isEqualTo("CALL");
		assertThat(korean.get("actions").get(1).get("value").asText()).isEqualTo("031-220-2502");

		JsonNode etc = node("dept:" + etcDeptId);
		assertThat(etc.get("parentId").asText()).isEqualTo("college:0");
		assertThat(etc.get("message").asText()).contains("위치: 중앙도서관 2층").doesNotContain("전화", "FAX", "업무시간");
		assertThat(etc.get("actions")).hasSize(1);
	}

	@Test
	@DisplayName("공지_목록과_본문_미리보기_200자")
	void noticeFlow() throws Exception {
		JsonNode list = node("notice");
		assertThat(options(list).get("notice:" + noticeId)).startsWith("서버 점검 안내 (");

		JsonNode detail = node("notice:" + noticeId);
		assertThat(detail.get("message").asText()).contains("서버 점검 안내", "가".repeat(200) + "…")
			.doesNotContain("가".repeat(201));
		assertThat(detail.get("actions").get(0).get("type").asText()).isEqualTo("OPEN_NOTICE");
		assertThat(detail.get("actions").get(0).get("targetId").asLong()).isEqualTo(noticeId);
	}

	@Test
	@DisplayName("없는_대상은_200과_안내문구_잘못된_ID는_400")
	void missingAndInvalid() throws Exception {
		for (String id : new String[] {"notice:999999", "dept:999999", "building:999999", "cafeteria:999999",
			"college:999999", "facility:GYM"}) {
			JsonNode node = node(id);
			assertThat(node.get("message").asText()).as(id).contains("찾지 못했어요");
			assertThat(options(node)).containsKey("root");
		}
		for (String id : new String[] {"unknown", "dept:abc", "facility:NOPE", "guide:nope", "root:1",
			"notice:-1", "x".repeat(60)}) {
			int status = mockMvc.perform(get("/chatbot/nodes/{id}", id)).andReturn().getResponse().getStatus();
			assertThat(status).as(id).isEqualTo(400);
		}
	}

	@Test
	@DisplayName("Accept_헤더가_없거나_모든_형식이어도_응답은_JSON")
	void responsesDefaultToJson() throws Exception {
		// 의존성에 XML 변환 모듈(jackson-dataformat-xml)이 섞여 들어와도 API 응답은 JSON이어야 한다.
		// (firebase-admin 9.12.0이 이 모듈을 가져온다. build.gradle에서 제외)
		for (String accept : new String[] {null, "*/*"}) {
			var req = get("/chatbot/nodes/root");
			if (accept != null) {
				req.header("Accept", accept);
			}
			MvcResult result = mockMvc.perform(req).andReturn();
			assertThat(result.getResponse().getContentType()).as("Accept=%s", accept).startsWith("application/json");
		}
	}
}
