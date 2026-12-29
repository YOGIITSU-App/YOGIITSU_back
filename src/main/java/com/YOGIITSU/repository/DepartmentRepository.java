package com.YOGIITSU.repository;

import com.YOGIITSU.entity.Department;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DepartmentRepository extends JpaRepository<Department, Long> {

	List<Department> findAllByOrderByCollegeNameAscDepartmentNameAsc();

	List<Department> findByCollegeIdOrderByDepartmentNameAsc(Long collegeId);

	List<Department> findByCollegeIdIsNullOrderByDepartmentNameAsc();

	@Query("SELECT d FROM Department d LEFT JOIN FETCH d.building WHERE d.id = :id")
	Optional<Department> findByIdWithBuilding(@Param("id") Long id);

	long countByBuilding_Id(Long buildingId);
}
