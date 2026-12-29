package com.YOGIITSU.service;

import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto;
import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto.Action;
import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto.Option;
import com.YOGIITSU.dto.ResponseDto.ChatbotNodeResponseDto.Screen;
import com.YOGIITSU.dto.ResponseDto.ShuttleScheduleResponseDto;
import com.YOGIITSU.dto.ResponseDto.WeeklyCafeteriaResponseDto;
import com.YOGIITSU.dto.ResponseDto.WeeklyCafeteriaResponseDto.CafeteriaMenuWithIndexDto;
import com.YOGIITSU.entity.Building;
import com.YOGIITSU.entity.BuildingFacility;
import com.YOGIITSU.entity.Cafeteria;
import com.YOGIITSU.entity.Department;
import com.YOGIITSU.entity.Notice;
import com.YOGIITSU.enums.FacilityDetailType;
import com.YOGIITSU.exception.validation.InvalidArgumentException;
import com.YOGIITSU.repository.BuildingFacilityRepository;
import com.YOGIITSU.repository.BuildingRepository;
import com.YOGIITSU.repository.CafeteriaRepository;
import com.YOGIITSU.repository.DepartmentRepository;
import com.YOGIITSU.repository.NoticeRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 선택형 챗봇
 * 외부 AI를 쓰지 않고, 정해진 메뉴 구성과 DB 조회 결과로 답변을 만든다.
 * 노드 ID는 "종류" 또는 "종류:값" 형식이며, 앱은 응답으로 받은 ID를 그대로 다시 요청한다.
 */
@Service
@Transactional(readOnly = true)
public class ChatbotService {

	static final String ROOT = "root";
	static final int MAX_OPTIONS = 30;
	static final int NOTICE_PREVIEW_LENGTH = 200;

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final DateTimeFormatter DAY_FORMAT =
		DateTimeFormatter.ofPattern("M월 d일(E)", Locale.KOREAN);
	private static final DateTimeFormatter NOTICE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy.MM.dd");
	private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
	private static final Pattern PHONE_PATTERN = Pattern.compile("0\\d{1,2}-\\d{3,4}-\\d{4}");
	private static final Option HOME = new Option(ROOT, "처음으로");

	/** 앱 이용 안내 (고정 답변). 순서대로 선택지에 표시된다. */
	private static final Map<String, Guide> GUIDES = new LinkedHashMap<>();

	static {
		GUIDES.put("password", new Guide("비밀번호를 바꾸고 싶어요",
			"MY 탭 → 계정 → '비밀번호 변경'에서 이메일 인증 후 변경할 수 있어요.", Screen.MYPAGE, "MY 화면 열기"));
		GUIDES.put("email", new Guide("이메일을 바꾸고 싶어요",
			"MY 탭 → 계정 → '이메일 설정'에서 현재 이메일 인증 후 새 이메일로 바꿀 수 있어요.", Screen.MYPAGE, "MY 화면 열기"));
		GUIDES.put("account", new Guide("아이디·비밀번호를 잊었어요",
			"로그인 화면의 '아이디 찾기' / '비밀번호 찾기'에서 가입한 이메일로 확인할 수 있어요.", null, null));
		GUIDES.put("inquiry", new Guide("문의·오류 제보를 하고 싶어요",
			"MY 탭 → 이용 안내 → '문의'에서 남겨 주세요. 답변도 같은 곳에서 확인할 수 있어요.", Screen.INQUIRY, "문의하러 가기"));
		GUIDES.put("withdraw", new Guide("회원 탈퇴는 어떻게 하나요?",
			"MY 탭 → 기타 → '회원탈퇴'에서 진행할 수 있어요.\n탈퇴하면 즐겨찾기, 문의 등 계정 정보가 삭제돼요.", Screen.MYPAGE, "MY 화면 열기"));
	}

	private final CafeteriaRepository cafeteriaRepository;
	private final CafeteriaQueryService cafeteriaQueryService;
	private final BuildingRepository buildingRepository;
	private final BuildingFacilityRepository buildingFacilityRepository;
	private final DepartmentRepository departmentRepository;
	private final NoticeRepository noticeRepository;
	private final ShuttleService shuttleService;
	private final Clock clock;

	@Autowired
	public ChatbotService(CafeteriaRepository cafeteriaRepository, CafeteriaQueryService cafeteriaQueryService,
		BuildingRepository buildingRepository, BuildingFacilityRepository buildingFacilityRepository,
		DepartmentRepository departmentRepository, NoticeRepository noticeRepository,
		ShuttleService shuttleService) {
		this(cafeteriaRepository, cafeteriaQueryService, buildingRepository, buildingFacilityRepository,
			departmentRepository, noticeRepository, shuttleService, Clock.system(KST));
	}

	/** 테스트에서 현재 시각을 고정하기 위한 생성자 */
	ChatbotService(CafeteriaRepository cafeteriaRepository, CafeteriaQueryService cafeteriaQueryService,
		BuildingRepository buildingRepository, BuildingFacilityRepository buildingFacilityRepository,
		DepartmentRepository departmentRepository, NoticeRepository noticeRepository,
		ShuttleService shuttleService, Clock clock) {
		this.cafeteriaRepository = cafeteriaRepository;
		this.cafeteriaQueryService = cafeteriaQueryService;
		this.buildingRepository = buildingRepository;
		this.buildingFacilityRepository = buildingFacilityRepository;
		this.departmentRepository = departmentRepository;
		this.noticeRepository = noticeRepository;
		this.shuttleService = shuttleService;
		this.clock = clock;
	}

	public ChatbotNodeResponseDto getNode(String nodeId) {
		if (nodeId == null || nodeId.isBlank() || nodeId.length() > 50) {
			throw new InvalidArgumentException("알 수 없는 챗봇 메뉴입니다.");
		}
		int sep = nodeId.indexOf(':');
		String kind = sep < 0 ? nodeId : nodeId.substring(0, sep);
		String arg = sep < 0 ? null : nodeId.substring(sep + 1);

		if (arg == null) {
			return switch (kind) {
				case ROOT -> root();
				case "cafeteria" -> cafeteriaList();
				case "facility" -> facilityTypes();
				case "dept" -> collegeList();
				case "shuttle" -> shuttle();
				case "notice" -> noticeList();
				case "guide" -> guideList();
				default -> throw new InvalidArgumentException("알 수 없는 챗봇 메뉴입니다.");
			};
		}
		return switch (kind) {
			case "cafeteria" -> cafeteriaMenu(nodeId, parseId(arg));
			case "facility" -> facilityLocations(nodeId, parseFacilityType(arg));
			case "building" -> buildingSummary(nodeId, parseId(arg));
			case "college" -> departmentList(nodeId, parseId(arg));
			case "dept" -> departmentDetail(nodeId, parseId(arg));
			case "notice" -> noticeDetail(nodeId, parseId(arg));
			case "guide" -> guideDetail(nodeId, arg);
			default -> throw new InvalidArgumentException("알 수 없는 챗봇 메뉴입니다.");
		};
	}

	// ----- 처음 화면 -----

	private ChatbotNodeResponseDto root() {
		return new ChatbotNodeResponseDto(ROOT, null,
			"안녕하세요! 무엇을 도와드릴까요?",
			List.of(
				new Option("cafeteria", "🍚 오늘의 학식"),
				new Option("facility", "🏪 편의시설 찾기"),
				new Option("dept", "🏫 학과·사무실 안내"),
				new Option("shuttle", "🚌 셔틀버스"),
				new Option("notice", "📢 공지사항"),
				new Option("guide", "❓ 앱 이용 안내")
			),
			List.of());
	}

	// ----- 학식 -----

	private ChatbotNodeResponseDto cafeteriaList() {
		Set<Long> buildingIds = cafeteriaRepository.findAll().stream()
			.map(Cafeteria::getBuildingId)
			.collect(Collectors.toCollection(LinkedHashSet::new));
		List<Option> options = buildingRepository.findAllById(buildingIds).stream()
			.sorted((a, b) -> a.getName().compareTo(b.getName()))
			.map(b -> new Option("cafeteria:" + b.getId(), b.getName()))
			.collect(Collectors.toCollection(ArrayList::new));
		if (options.isEmpty()) {
			return notFound("cafeteria", ROOT, "등록된 식당이 없어요.");
		}
		return node("cafeteria", ROOT, "어느 식당의 메뉴를 볼까요?", options, List.of());
	}

	private ChatbotNodeResponseDto cafeteriaMenu(String nodeId, Long buildingId) {
		Optional<Building> building = buildingRepository.findById(buildingId);
		if (building.isEmpty() || cafeteriaRepository.findByBuildingId(buildingId).isEmpty()) {
			return notFound(nodeId, "cafeteria", "해당 식당 정보를 찾지 못했어요.");
		}
		LocalDate today = LocalDate.now(clock.withZone(KST));
		WeeklyCafeteriaResponseDto weekly = cafeteriaQueryService.getWeeklyByBuilding(buildingId);
		List<CafeteriaMenuWithIndexDto> todayMenus = weekly.getMenus() == null ? List.of()
			: weekly.getMenus().stream()
				.filter(m -> today.equals(m.getMealDate()))
				.filter(m -> m.getItems() != null && !m.getItems().isEmpty())
				.toList();

		List<Action> actions = List.of(
			Action.openScreen(Screen.MEAL, "이번 주 메뉴 보기"),
			Action.openBuilding(buildingId));
		List<Option> options = List.of(new Option("cafeteria", "다른 식당 보기"));
		String name = building.get().getName();

		if (todayMenus.isEmpty()) {
			return node(nodeId, "cafeteria",
				"오늘(" + today.format(DAY_FORMAT) + ") " + name + "에는 등록된 메뉴가 없어요.\n"
					+ "이번 주 메뉴는 학식 화면에서 확인할 수 있어요.",
				options, actions);
		}
		StringBuilder sb = new StringBuilder("🍚 ").append(today.format(DAY_FORMAT))
			.append(' ').append(name).append(" 학식");
		for (CafeteriaMenuWithIndexDto m : todayMenus) {
			sb.append("\n\n[").append(joinNonBlank(" · ", m.getPlace(), m.getMealType(), m.getCorner()))
				.append("]\n").append(String.join(", ", m.getItems()));
		}
		return node(nodeId, "cafeteria", sb.toString(), options, actions);
	}

	// ----- 편의시설 -----

	private ChatbotNodeResponseDto facilityTypes() {
		Set<FacilityDetailType> existing = Set.copyOf(buildingFacilityRepository.findDistinctTypes());
		List<Option> options = new ArrayList<>();
		for (FacilityDetailType type : FacilityDetailType.values()) {
			if (existing.contains(type)) {
				options.add(new Option("facility:" + type.name(), type.getDescription()));
			}
		}
		if (options.isEmpty()) {
			return notFound("facility", ROOT, "등록된 편의시설이 없어요.");
		}
		return node("facility", ROOT, "어떤 시설을 찾으세요?", options, List.of());
	}

	private ChatbotNodeResponseDto facilityLocations(String nodeId, FacilityDetailType type) {
		List<BuildingFacility> facilities = buildingFacilityRepository.findByTypeWithBuilding(type);
		if (facilities.isEmpty()) {
			return notFound(nodeId, "facility", type.getDescription() + " 위치 정보를 찾지 못했어요.");
		}
		// 건물별로 층을 묶는다. (예: "중앙도서관 1F, 2F")
		Map<Long, String> buildingNames = new LinkedHashMap<>();
		Map<Long, Set<String>> floors = new LinkedHashMap<>();
		for (BuildingFacility f : facilities) {
			Long id = f.getBuilding().getId();
			buildingNames.putIfAbsent(id, f.getBuilding().getName());
			Set<String> set = floors.computeIfAbsent(id, k -> new LinkedHashSet<>());
			String floor = normalizeFloor(f.getFloor());
			if (floor != null) {
				set.add(floor);
			}
		}
		StringBuilder sb = new StringBuilder(type.getDescription())
			.append(subjectParticle(type.getDescription())).append(" 있는 곳 (").append(buildingNames.size()).append("곳)\n");
		List<Option> options = new ArrayList<>();
		buildingNames.forEach((id, name) -> {
			sb.append("\n• ").append(name);
			if (!floors.get(id).isEmpty()) {
				sb.append(' ').append(String.join(", ", floors.get(id)));
			}
			options.add(new Option("building:" + id, name));
		});
		sb.append("\n\n건물을 선택하면 자세한 정보를 볼 수 있어요.");
		options.add(new Option("facility", "다른 시설 찾기"));
		return node(nodeId, "facility", sb.toString(), options, List.of());
	}

	private ChatbotNodeResponseDto buildingSummary(String nodeId, Long buildingId) {
		Optional<Building> found = buildingRepository.findById(buildingId);
		if (found.isEmpty()) {
			return notFound(nodeId, "facility", "해당 건물 정보를 찾지 못했어요.");
		}
		StringBuilder sb = new StringBuilder("🏢 ").append(found.get().getName());
		List<BuildingFacility> facilities = buildingFacilityRepository.findByBuilding_IdOrderByNameAsc(buildingId);
		if (!facilities.isEmpty()) {
			sb.append("\n\n편의시설");
			for (BuildingFacility f : facilities) {
				sb.append("\n• ").append(f.getName());
				String floor = normalizeFloor(f.getFloor());
				if (floor != null) {
					sb.append(" (").append(floor).append(')');
				}
			}
		}
		long departments = departmentRepository.countByBuilding_Id(buildingId);
		if (departments > 0) {
			sb.append("\n\n학과·사무실 ").append(departments).append("곳이 있어요.");
		}
		sb.append("\n\n위치와 층별 안내는 건물 상세에서 볼 수 있어요.");
		return node(nodeId, "facility", sb.toString(),
			List.of(new Option("facility", "다른 시설 찾기")),
			List.of(Action.openBuilding(buildingId)));
	}

	// ----- 학과·사무실 -----

	private ChatbotNodeResponseDto collegeList() {
		// 단과대 ID가 없는 학과는 "기타"(college:0)로 묶는다.
		Map<Long, String> colleges = new LinkedHashMap<>();
		boolean hasEtc = false;
		for (Department d : departmentRepository.findAllByOrderByCollegeNameAscDepartmentNameAsc()) {
			if (d.getCollegeId() == null) {
				hasEtc = true;
			} else {
				colleges.putIfAbsent(d.getCollegeId(), d.getCollegeName());
			}
		}
		List<Option> options = new ArrayList<>();
		colleges.forEach((id, name) -> options.add(new Option("college:" + id, name)));
		if (hasEtc) {
			options.add(new Option("college:0", "기타"));
		}
		if (options.isEmpty()) {
			return notFound("dept", ROOT, "등록된 학과 정보가 없어요.");
		}
		return node("dept", ROOT, "단과대(건물)를 선택해 주세요.", options, List.of());
	}

	private ChatbotNodeResponseDto departmentList(String nodeId, Long collegeId) {
		List<Department> departments = collegeId == 0
			? departmentRepository.findByCollegeIdIsNullOrderByDepartmentNameAsc()
			: departmentRepository.findByCollegeIdOrderByDepartmentNameAsc(collegeId);
		if (departments.isEmpty()) {
			return notFound(nodeId, "dept", "해당 단과대의 학과 정보를 찾지 못했어요.");
		}
		List<Option> options = departments.stream()
			.map(d -> new Option("dept:" + d.getId(), d.getDepartmentName()))
			.collect(Collectors.toCollection(ArrayList::new));
		return node(nodeId, "dept", "학과(사무실)를 선택해 주세요.", options, List.of());
	}

	private ChatbotNodeResponseDto departmentDetail(String nodeId, Long departmentId) {
		Optional<Department> found = departmentRepository.findByIdWithBuilding(departmentId);
		if (found.isEmpty()) {
			return notFound(nodeId, "dept", "해당 학과 정보를 찾지 못했어요.");
		}
		Department d = found.get();
		String parent = "college:" + (d.getCollegeId() == null ? 0 : d.getCollegeId());
		StringBuilder sb = new StringBuilder(d.getDepartmentName()).append('\n');
		appendLine(sb, "📍 위치", d.getLocation());
		String dialNumber = firstPhoneNumber(d.getPhone());
		// 전화번호 칸에 이메일만 들어 있는 사무실은 연락처로 표시한다.
		appendLine(sb, dialNumber != null || !hasText(d.getPhone()) ? "📞 전화" : "✉️ 연락처", d.getPhone());
		appendLine(sb, "📠 FAX", d.getFax());
		appendLine(sb, "🕘 업무시간", d.getOfficeHours());

		List<Action> actions = new ArrayList<>();
		// 건물 정보가 없는 학과(데이터 불일치)는 건물 상세 버튼 없이 안내한다.
		if (d.getBuilding() != null) {
			actions.add(Action.openBuilding(d.getBuilding().getId()));
		}
		if (dialNumber != null) {
			actions.add(Action.call(dialNumber));
		}
		return node(nodeId, parent, sb.toString().trim(),
			List.of(new Option(parent, "다른 학과 보기")), actions);
	}

	// ----- 셔틀버스 -----

	private ChatbotNodeResponseDto shuttle() {
		ShuttleScheduleResponseDto schedule = shuttleService.getOriginalShuttleSchedule();
		LocalTime now = LocalTime.now(clock.withZone(KST));
		List<String> timeTable = schedule.timeTable();
		List<String> upcoming = timeTable.stream()
			.filter(t -> !LocalTime.parse(t, TIME_FORMAT).isBefore(now))
			.limit(2)
			.toList();

		StringBuilder sb = new StringBuilder("🚌 교내 셔틀버스\n\n");
		if (upcoming.isEmpty()) {
			sb.append("오늘 운행은 끝났어요.");
			if (!timeTable.isEmpty()) {
				sb.append(" 첫차는 ").append(timeTable.get(0)).append("에 출발해요.");
			}
		} else {
			sb.append("다음 출발: ").append(String.join(", ", upcoming));
		}
		sb.append("\n전체 시간표: ").append(String.join(", ", timeTable));
		sb.append("\n노선: ").append(String.join(" → ", schedule.route()));
		sb.append("\n\n운행 일정은 학사 일정에 따라 달라질 수 있어요.");
		return node("shuttle", ROOT, sb.toString(), List.of(),
			List.of(Action.openScreen(Screen.SHUTTLE, "셔틀 화면 열기")));
	}

	// ----- 공지사항 -----

	private ChatbotNodeResponseDto noticeList() {
		List<Notice> notices = noticeRepository.findTop5ByOrderByNoticeAtDesc();
		List<Action> actions = List.of(Action.openScreen(Screen.NOTICE_LIST, "공지사항 전체 보기"));
		if (notices.isEmpty()) {
			return new ChatbotNodeResponseDto("notice", ROOT, "등록된 공지사항이 없어요.",
				List.of(HOME), actions);
		}
		List<Option> options = notices.stream()
			.map(n -> new Option("notice:" + n.getNoticeId(),
				n.getNoticeTitle() + " (" + n.getNoticeAt().format(NOTICE_DATE_FORMAT) + ")"))
			.collect(Collectors.toCollection(ArrayList::new));
		return node("notice", ROOT, "최근 공지사항이에요. 제목을 선택하면 내용을 볼 수 있어요.", options, actions);
	}

	private ChatbotNodeResponseDto noticeDetail(String nodeId, Long noticeId) {
		Optional<Notice> found = noticeRepository.findById(noticeId);
		if (found.isEmpty()) {
			return notFound(nodeId, "notice", "해당 공지사항을 찾지 못했어요. 삭제되었을 수 있어요.");
		}
		Notice n = found.get();
		String content = n.getNoticeContent() == null ? "" : n.getNoticeContent().strip();
		if (content.length() > NOTICE_PREVIEW_LENGTH) {
			content = content.substring(0, NOTICE_PREVIEW_LENGTH) + "…";
		}
		String message = n.getNoticeTitle() + "\n" + n.getNoticeAt().format(NOTICE_DATE_FORMAT)
			+ "\n\n" + content;
		return node(nodeId, "notice", message,
			List.of(new Option("notice", "다른 공지 보기")),
			List.of(Action.openNotice(noticeId)));
	}

	// ----- 앱 이용 안내 -----

	private ChatbotNodeResponseDto guideList() {
		List<Option> options = new ArrayList<>();
		GUIDES.forEach((key, guide) -> options.add(new Option("guide:" + key, guide.question())));
		return node("guide", ROOT, "궁금한 내용을 선택해 주세요.", options, List.of());
	}

	private ChatbotNodeResponseDto guideDetail(String nodeId, String key) {
		Guide guide = GUIDES.get(key);
		if (guide == null) {
			throw new InvalidArgumentException("알 수 없는 챗봇 메뉴입니다.");
		}
		List<Action> actions = guide.screen() == null ? List.of()
			: List.of(Action.openScreen(guide.screen(), guide.actionLabel()));
		return node(nodeId, "guide", guide.answer(),
			List.of(new Option("guide", "다른 안내 보기")), actions);
	}

	// ----- 공통 -----

	/** 선택지 수를 제한하고, 이전 단계가 처음 화면이 아니면 "이전으로"를, 항상 "처음으로"를 덧붙인다. */
	private ChatbotNodeResponseDto node(String nodeId, String parentId, String message,
		List<Option> options, List<Action> actions) {
		List<Option> all = new ArrayList<>(options.size() > MAX_OPTIONS ? options.subList(0, MAX_OPTIONS) : options);
		boolean hasBack = all.stream().anyMatch(o -> o.nodeId().equals(parentId));
		if (parentId != null && !ROOT.equals(parentId) && !hasBack) {
			all.add(new Option(parentId, "이전으로"));
		}
		all.add(HOME);
		return new ChatbotNodeResponseDto(nodeId, parentId, message, all, actions);
	}

	private ChatbotNodeResponseDto notFound(String nodeId, String parentId, String message) {
		return node(nodeId, parentId, message, List.of(), List.of());
	}

	private Long parseId(String arg) {
		if (arg == null || !arg.matches("\\d{1,18}")) {
			throw new InvalidArgumentException("알 수 없는 챗봇 메뉴입니다.");
		}
		return Long.parseLong(arg);
	}

	private FacilityDetailType parseFacilityType(String arg) {
		try {
			return FacilityDetailType.valueOf(arg);
		} catch (IllegalArgumentException e) {
			throw new InvalidArgumentException("알 수 없는 챗봇 메뉴입니다.");
		}
	}

	/** 층 값이 비었거나 "NULL", "-", "미상"처럼 의미 없는 값이면 null을 돌려준다. */
	static String normalizeFloor(String floor) {
		if (!hasText(floor)) {
			return null;
		}
		String f = floor.trim();
		if ("NULL".equalsIgnoreCase(f) || "-".equals(f) || "미상".equals(f)) {
			return null;
		}
		return f;
	}

	/**
	 * 전화 걸기에 쓸 수 있는 첫 번째 전화번호를 찾는다.
	 * "031-220-2213~5", "031-220-2222, 2211"처럼 여러 번호가 적힌 값에서는 첫 번호만 쓰고,
	 * 이메일처럼 전화번호가 없는 값이면 null을 돌려준다.
	 */
	static String firstPhoneNumber(String value) {
		if (!hasText(value)) {
			return null;
		}
		Matcher m = PHONE_PATTERN.matcher(value);
		return m.find() ? m.group() : null;
	}

	private static void appendLine(StringBuilder sb, String label, String value) {
		if (hasText(value)) {
			sb.append('\n').append(label).append(": ").append(value.trim());
		}
	}

	private static String joinNonBlank(String delimiter, String... values) {
		List<String> parts = new ArrayList<>();
		for (String v : values) {
			if (hasText(v)) {
				parts.add(v.trim());
			}
		}
		return String.join(delimiter, parts);
	}

	/** 마지막 글자의 받침 유무에 따라 주격 조사(이/가)를 고른다. */
	static String subjectParticle(String word) {
		if (!hasText(word)) {
			return "이(가)";
		}
		char last = word.charAt(word.length() - 1);
		if (last < 0xAC00 || last > 0xD7A3) {
			return "이(가)";
		}
		return (last - 0xAC00) % 28 == 0 ? "가" : "이";
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	private record Guide(String question, String answer, Screen screen, String actionLabel) {
	}
}
