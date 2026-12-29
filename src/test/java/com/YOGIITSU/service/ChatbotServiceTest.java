package com.YOGIITSU.service;

import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto;
import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto.ActionType;
import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto.Option;
import com.YOGIITSU.entity.Department;
import com.YOGIITSU.exception.validation.InvalidArgumentException;
import com.YOGIITSU.repository.BuildingFacilityRepository;
import com.YOGIITSU.repository.BuildingRepository;
import com.YOGIITSU.repository.CafeteriaRepository;
import com.YOGIITSU.repository.DepartmentRepository;
import com.YOGIITSU.repository.NoticeRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatbotServiceTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	@Mock
	private CafeteriaRepository cafeteriaRepository;
	@Mock
	private CafeteriaQueryService cafeteriaQueryService;
	@Mock
	private BuildingRepository buildingRepository;
	@Mock
	private BuildingFacilityRepository buildingFacilityRepository;
	@Mock
	private DepartmentRepository departmentRepository;
	@Mock
	private NoticeRepository noticeRepository;

	private ChatbotService serviceAt(String kstDateTime) {
		Clock clock = Clock.fixed(Instant.parse(kstDateTime + "+09:00"), KST);
		return new ChatbotService(cafeteriaRepository, cafeteriaQueryService, buildingRepository,
			buildingFacilityRepository, departmentRepository, noticeRepository, new ShuttleService(), clock);
	}

	@Test
	@DisplayName("처음_화면은_여섯_개_메뉴를_제공")
	void root() {
		ChatbotNodeResponseDto node = serviceAt("2026-06-03T10:00:00").getNode("root");

		assertThat(node.parentId()).isNull();
		assertThat(node.options()).extracting(Option::nodeId)
			.containsExactly("cafeteria", "facility", "dept", "shuttle", "notice", "guide");
		assertThat(node.actions()).isEmpty();
	}

	@Test
	@DisplayName("셔틀_운행중에는_다음_출발_두_편_안내")
	void shuttle_upcoming() {
		ChatbotNodeResponseDto node = serviceAt("2026-06-03T12:30:00").getNode("shuttle");

		assertThat(node.message()).contains("다음 출발: 13:20, 14:20", "전체 시간표: 09:10", "인문대 승차 → ");
		assertThat(node.actions().get(0).type()).isEqualTo(ActionType.OPEN_SCREEN);
		assertThat(node.actions().get(0).value()).isEqualTo("SHUTTLE");
		assertThat(node.options()).extracting(Option::nodeId).containsExactly("root");
	}

	@Test
	@DisplayName("셔틀_막차_이후에는_운행_종료와_첫차_안내")
	void shuttle_ended() {
		ChatbotNodeResponseDto node = serviceAt("2026-06-03T18:00:00").getNode("shuttle");

		assertThat(node.message()).contains("오늘 운행은 끝났어요. 첫차는 09:10에 출발해요.")
			.doesNotContain("다음 출발");
	}

	@Test
	@DisplayName("선택지는_최대_30개와_이전으로_처음으로")
	void optionsAreLimited() {
		List<Department> departments = new ArrayList<>();
		for (long i = 1; i <= 40; i++) {
			departments.add(Department.builder().id(i).collegeId(2L).collegeName("단과대")
				.departmentName("학과" + i).location("위치").build());
		}
		when(departmentRepository.findByCollegeIdOrderByDepartmentNameAsc(2L)).thenReturn(departments);

		ChatbotNodeResponseDto node = serviceAt("2026-06-03T10:00:00").getNode("college:2");

		assertThat(node.options()).hasSize(32);
		assertThat(node.options().get(29).nodeId()).isEqualTo("dept:30");
		assertThat(node.options().get(30)).isEqualTo(new Option("dept", "이전으로"));
		assertThat(node.options().get(31)).isEqualTo(new Option("root", "처음으로"));
	}

	@Test
	@DisplayName("건물_정보가_없는_학과도_건물_버튼_없이_안내")
	void departmentWithoutBuilding() {
		when(departmentRepository.findByIdWithBuilding(1L)).thenReturn(java.util.Optional.of(
			Department.builder().id(1L).collegeId(1L).collegeName("인성교양대학")
				.departmentName("인성교양대학").location("본관 1층").phone("031-000-0000").build()));

		ChatbotNodeResponseDto node = serviceAt("2026-06-03T10:00:00").getNode("dept:1");

		assertThat(node.message()).contains("인성교양대학", "위치: 본관 1층");
		assertThat(node.actions()).extracting(a -> a.type()).containsExactly(ActionType.CALL);
		assertThat(node.parentId()).isEqualTo("college:1");
	}

	@Test
	@DisplayName("앱_이용_안내는_고정_답변과_화면_이동_버튼")
	void guide() {
		ChatbotService service = serviceAt("2026-06-03T10:00:00");

		assertThat(service.getNode("guide").options()).extracting(Option::nodeId)
			.containsExactly("guide:password", "guide:email", "guide:account", "guide:inquiry",
				"guide:withdraw", "root");

		ChatbotNodeResponseDto inquiry = service.getNode("guide:inquiry");
		assertThat(inquiry.message()).contains("'문의'");
		assertThat(inquiry.actions().get(0).value()).isEqualTo("INQUIRY");
		assertThat(inquiry.options()).extracting(Option::nodeId).containsExactly("guide", "root");

		assertThat(service.getNode("guide:account").actions()).isEmpty();
	}

	@Test
	@DisplayName("알_수_없는_노드는_예외")
	void invalidNode() {
		ChatbotService service = serviceAt("2026-06-03T10:00:00");

		for (String id : new String[] {null, "", " ", "nope", "dept:1x", "building", "college"}) {
			assertThatThrownBy(() -> service.getNode(id)).as(String.valueOf(id))
				.isInstanceOf(InvalidArgumentException.class);
		}
	}

	@Test
	@DisplayName("의미없는_층_값은_표시하지_않음")
	void normalizeFloor() {
		assertThat(ChatbotService.normalizeFloor(" 1F ")).isEqualTo("1F");
		for (String v : new String[] {null, "", " ", "NULL", "null", "-", "미상"}) {
			assertThat(ChatbotService.normalizeFloor(v)).as(String.valueOf(v)).isNull();
		}
	}

	@Test
	@DisplayName("전화_걸기에는_첫_번째_전화번호만_사용")
	void firstPhoneNumber() {
		assertThat(ChatbotService.firstPhoneNumber("031-220-2502")).isEqualTo("031-220-2502");
		assertThat(ChatbotService.firstPhoneNumber("031-220-2213~5")).isEqualTo("031-220-2213");
		assertThat(ChatbotService.firstPhoneNumber("031-220-2352~4, 229-8423")).isEqualTo("031-220-2352");
		assertThat(ChatbotService.firstPhoneNumber("031-220-2540(한국화), 031-220-2541(서양화)"))
			.isEqualTo("031-220-2540");
		assertThat(ChatbotService.firstPhoneNumber("lib@suwon.ac.kr")).isNull();
		assertThat(ChatbotService.firstPhoneNumber(null)).isNull();
	}

	@Test
	@DisplayName("전화번호_칸에_이메일만_있으면_전화_버튼_없이_연락처로_표시")
	void departmentWithEmailInPhone() {
		when(departmentRepository.findByIdWithBuilding(64L)).thenReturn(java.util.Optional.of(
			Department.builder().id(64L).collegeId(9L).collegeName("중앙도서관")
				.departmentName("학술정보팀").location("중앙도서관 2층").phone("lib@suwon.ac.kr").build()));

		ChatbotNodeResponseDto node = serviceAt("2026-06-03T10:00:00").getNode("dept:64");

		assertThat(node.message()).contains("✉️ 연락처: lib@suwon.ac.kr").doesNotContain("📞");
		assertThat(node.actions()).isEmpty();
	}

	@Test
	@DisplayName("받침에_따라_조사_선택")
	void subjectParticle() {
		assertThat(ChatbotService.subjectParticle("프린터기")).isEqualTo("가");
		assertThat(ChatbotService.subjectParticle("편의점")).isEqualTo("이");
		assertThat(ChatbotService.subjectParticle("ATM")).isEqualTo("이(가)");
	}
}
