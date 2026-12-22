package com.YOGIITSU.repository;

import com.YOGIITSU.dto.ResponseDto.BuildingListResponseDto;
import com.YOGIITSU.entity.Building;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BuildingRepository extends JpaRepository<Building, Long> {

	// 입력된 검색어(query)가 포함된 건물 이름을 최대 6개까지 반환
	List<Building> findTop6ByNameContainingOrderByNameAsc(String query);

	// 건물 ID로 건물 조회 (상세 조회용)
	// 컬렉션 여러 개를 동시에 fetch join하면 결과 행 수가 각 컬렉션 크기의 곱이 되므로,
	// 시설만 fetch join하고 태그/층별 이미지/학과는 트랜잭션 안에서 지연 로딩(컬렉션당 1쿼리)한다.
	@Query("SELECT b FROM Building b " +
		"LEFT JOIN FETCH b.buildingFacilities " +
		"WHERE b.id = :id")
	Optional<Building> findByIdWithFacilities(@Param("id") Long id);

	@Query("SELECT new com.YOGIITSU.dto.ResponseDto.BuildingListResponseDto(" +
		"b.id, " +
		"b.name, " +
		"MIN(d.collegeId), " +
		"MIN(d.collegeName), " +
		"b.imageUrl, " +
		"false) " +
		"FROM Building b LEFT JOIN b.departments d " +
		"GROUP BY b.id, b.name, b.imageUrl " +
		"ORDER BY b.id")
	List<BuildingListResponseDto> findAllSimpleList();
}