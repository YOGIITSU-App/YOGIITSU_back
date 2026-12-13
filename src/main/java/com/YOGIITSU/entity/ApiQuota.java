package com.YOGIITSU.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "api_quota")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiQuota {

	@Id
	@Column(name = "quota_date", nullable = false)
	private LocalDate quotaDate;

	@Column(name = "used", nullable = false)
	private int used;

	@Column(name = "uncached_used", nullable = false)
	private int uncachedUsed;

	@Column(name = "limit_count", nullable = false)
	private int limitCount;

	@Column(name = "uncached_limit", nullable = false)
	private int uncachedLimit;
}