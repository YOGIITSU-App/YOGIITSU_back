package com.YOGIITSU.service;

import com.YOGIITSU.entity.Building;
import com.YOGIITSU.repository.BuildingRepository;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class BuildingLookupService {

	private final JdbcTemplate jdbc;
	private final BuildingRepository buildingRepository;

	public Optional<Long> findBuildingIdByName(String buildingName) {
		try {
			return jdbc.query(
				"SELECT id FROM buildings WHERE name = ? LIMIT 1",
				ps -> ps.setString(1, buildingName),
				rs -> rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty()
			);

		} catch (DataAccessException e) {
			log.error("findBuildingIdByName 실패: {}", buildingName, e);
			return Optional.empty();
		}
	}

	/**
	 * 주어진 좌표에서 임계 거리 이내의 최근접 건물을 반환한다.
	 * 건물 수가 적어 전체 로드 후 메모리에서 하버사인 계산한다.
	 */
	public Optional<Building> findNearestWithinThreshold(double lat, double lon, double thresholdMeters) {
		List<Building> buildings = buildingRepository.findAll();
		Building nearest = null;
		double minDistance = Double.MAX_VALUE;

		for (Building building : buildings) {
			if (building.getLatitude() == null || building.getLongitude() == null) {
				continue;
			}
			double distance = haversineMeters(lat, lon, building.getLatitude(), building.getLongitude());
			if (distance < minDistance) {
				minDistance = distance;
				nearest = building;
			}
		}

		if (nearest != null && minDistance <= thresholdMeters) {
			return Optional.of(nearest);
		}
		return Optional.empty();
	}

	private double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
		final double R = 6_371_000.0;
		double dLat = Math.toRadians(lat2 - lat1);
		double dLon = Math.toRadians(lon2 - lon1);
		double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
			+ Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
			* Math.sin(dLon / 2) * Math.sin(dLon / 2);
		return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
	}

	public Optional<String> findBuildingNameById(Long buildingId) {
		try {
			return jdbc.query(
				"SELECT name FROM buildings WHERE id = ? LIMIT 1",
				ps -> ps.setLong(1, buildingId),
				rs -> rs.next() ? Optional.of(rs.getString(1)) : Optional.empty()
			);
		} catch (DataAccessException e) {
			log.error("findBuildingNameById 실패: {}", buildingId, e);
			return Optional.empty();
		}
	}
}