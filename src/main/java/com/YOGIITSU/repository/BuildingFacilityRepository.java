package com.YOGIITSU.repository;

import com.YOGIITSU.entity.BuildingFacility;
import com.YOGIITSU.enums.FacilityDetailType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BuildingFacilityRepository extends JpaRepository<BuildingFacility, Long> {

	@Query("SELECT DISTINCT f.type FROM BuildingFacility f")
	List<FacilityDetailType> findDistinctTypes();

	@Query("SELECT f FROM BuildingFacility f JOIN FETCH f.building b "
		+ "WHERE f.type = :type ORDER BY b.name ASC, f.floor ASC")
	List<BuildingFacility> findByTypeWithBuilding(@Param("type") FacilityDetailType type);

	List<BuildingFacility> findByBuilding_IdOrderByNameAsc(Long buildingId);
}
