package com.YOGIITSU.service;

import com.YOGIITSU.converter.BuildingConverter;
import com.YOGIITSU.dto.ResponseDto.BuildingDetailResponseDto;
import com.YOGIITSU.entity.Building;
import com.YOGIITSU.entity.BuildingFacility;
import com.YOGIITSU.entity.BuildingFloorImage;
import com.YOGIITSU.entity.BuildingTag;
import com.YOGIITSU.entity.Department;
import com.YOGIITSU.enums.FacilityDetailType;
import com.YOGIITSU.repository.BuildingRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 건물 상세 조회의 쿼리 동작 검증 (H2 인메모리, MySQL 모드)
 * 테스트 자체의 트랜잭션은 끄고, 서비스의 트랜잭션 안에서 지연 로딩이 모두 끝나는지 확인한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({BuildingService.class, BuildingConverter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = {
	"spring.datasource.url=jdbc:h2:mem:buildingdetail;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"spring.datasource.driver-class-name=org.h2.Driver",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
	"spring.jpa.properties.hibernate.generate_statistics=true"
})
class BuildingDetailQueryTest {

	private static final int TAGS = 3;
	private static final int FACILITIES = 4;
	private static final int FLOOR_IMAGES = 2;
	private static final int DEPARTMENTS = 3;

	@Autowired
	private BuildingService buildingService;

	@Autowired
	private BuildingRepository buildingRepository;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Autowired
	private EntityManager entityManager;

	private Long buildingId;

	@BeforeEach
	void setUp() {
		buildingRepository.deleteAll();

		Building building = Building.builder()
			.name("종합강의동").latitude(37.2).longitude(126.9).imageUrl("https://example.com/1.png")
			.build();
		for (String tag : List.of("종강", "강의동", "ACE")) {
			building.getBuildingTags().add(BuildingTag.builder().building(building).name(tag).build());
		}
		building.getBuildingFacilities().add(facility(building, "프린터", "2F", FacilityDetailType.PRINTER));
		building.getBuildingFacilities().add(facility(building, "열람실", "1F", FacilityDetailType.READING_ROOM));
		building.getBuildingFacilities().add(facility(building, "자판기", "B1F", FacilityDetailType.VENDING_MACHINE));
		building.getBuildingFacilities().add(facility(building, "주차장", null, FacilityDetailType.PARKING));
		building.getBuildingFloorImages().add(new BuildingFloorImage(null, building, "2F", "https://example.com/2f.png"));
		building.getBuildingFloorImages().add(new BuildingFloorImage(null, building, "1F", "https://example.com/1f.png"));
		for (String dept : List.of("컴퓨터학부", "정보통신학부", "데이터과학부")) {
			building.getDepartments().add(Department.builder().building(building).collegeId(1L)
				.collegeName("지능형SW융합대학").departmentName(dept).location("종합강의동 3층").build());
		}
		buildingId = buildingRepository.save(building).getId();
	}

	private BuildingFacility facility(Building building, String name, String floor, FacilityDetailType type) {
		return BuildingFacility.builder().building(building).name(name).floor(floor).type(type).build();
	}

	@Test
	@DisplayName("건물_상세_조회_응답_내용과_정렬_유지")
	void getBuildingDetail_returnsSameContent() {
		// 테스트 트랜잭션 없이 호출: 서비스 트랜잭션 안에서 모든 컬렉션이 초기화되어야 한다
		BuildingDetailResponseDto detail = buildingService.getBuildingDetail(buildingId, null);

		assertThat(detail.getBuildingInfo().getName()).isEqualTo("종합강의동");
		assertThat(detail.getBuildingInfo().getTags()).containsExactly("ACE", "강의동", "종강");
		assertThat(detail.getBuildingInfo().getFacilities())
			.extracting(f -> f.getFloor() + ":" + f.getName())
			.containsExactly("B1F:자판기", "1F:열람실", "2F:프린터", "null:주차장");
		assertThat(detail.getFloorPlans()).extracting(f -> f.getFloor()).containsExactly("1F", "2F");
		// 학과는 ID 오름차순 (ID는 저장 순서에 따라 정해지므로 이름은 순서 무관 비교)
		assertThat(detail.getDepartments()).extracting(d -> d.getDepartmentName())
			.containsExactlyInAnyOrder("컴퓨터학부", "정보통신학부", "데이터과학부");
		assertThat(detail.getDepartments()).extracting(d -> d.getId()).isSorted();
		assertThat(detail.isFavorite()).isFalse();
	}

	@Test
	@DisplayName("건물_상세_조회는_컬렉션_곱만큼_행을_읽지_않음")
	void getBuildingDetail_doesNotLoadCartesianProduct() {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.clear();

		buildingService.getBuildingDetail(buildingId, null);

		// 건물+시설 1회, 태그/층별 이미지/학과 각 1회
		assertThat(statistics.getPrepareStatementCount()).isEqualTo(4);

		// 참고: 4개 컬렉션을 한 번에 조인하면 결과 행 수는 각 크기의 곱이 된다
		Number cartesianRows = (Number) entityManager.createNativeQuery(
				"SELECT COUNT(*) FROM buildings b "
					+ "LEFT JOIN building_tag t ON t.building_id = b.id "
					+ "LEFT JOIN building_facilities f ON f.building_id = b.id "
					+ "LEFT JOIN building_floor_image i ON i.building_id = b.id "
					+ "LEFT JOIN departments d ON d.building_id = b.id "
					+ "WHERE b.id = :id")
			.setParameter("id", buildingId)
			.getSingleResult();
		assertThat(cartesianRows.intValue()).isEqualTo(TAGS * FACILITIES * FLOOR_IMAGES * DEPARTMENTS);
	}
}
