package com.YOGIITSU.repository;

import com.YOGIITSU.entity.Member;
import com.YOGIITSU.entity.RecentSearch;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

// 테스트 메서드를 트랜잭션으로 감싸지 않아 실제 커밋된 결과로 검증한다.
@DataJpaTest(properties = {
	"spring.datasource.url=jdbc:h2:mem:recentsearch;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"spring.datasource.driver-class-name=org.h2.Driver",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
	"spring.test.database.replace=none",
	"spring.jpa.properties.hibernate.generate_statistics=true"
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RecentSearchRepositoryTest {

	@Autowired
	private RecentSearchRepository recentSearchRepository;

	@Autowired
	private MemberRepository memberRepository;

	@Autowired
	private EntityManagerFactory emf;

	@AfterEach
	void cleanup() {
		recentSearchRepository.deleteAll();
		memberRepository.deleteAll();
	}

	private Member saveMember() {
		String id = "u" + UUID.randomUUID().toString().substring(0, 8);
		return memberRepository.save(Member.builder()
			.memberId(id).password("encoded").email(id + "@gmail.com").userName(id)
			.role("USER").joinAt(LocalDateTime.now()).provider("local").build());
	}

	private void saveSearch(Member member, String keyword, LocalDateTime searchedAt) {
		recentSearchRepository.save(RecentSearch.builder()
			.member(member).keyword(keyword).searchedAt(searchedAt).build());
	}

	@Test
	@DisplayName("기준_시각_이전_검색어만_삭제되고_이후_검색어는_남는다")
	void deleteBySearchedAtBefore_deletesOnlyOlderRecords() {
		Member member = saveMember();
		LocalDateTime threshold = LocalDateTime.now().minusDays(30).truncatedTo(ChronoUnit.SECONDS);

		saveSearch(member, "오래된키워드", threshold.minusSeconds(1));
		saveSearch(member, "경계키워드", threshold);           // 같은 시각 — 남아야 함
		saveSearch(member, "최근키워드", threshold.plusSeconds(1));

		recentSearchRepository.deleteBySearchedAtBefore(threshold);

		assertThat(recentSearchRepository.findAll())
			.extracting(RecentSearch::getKeyword)
			.containsExactlyInAnyOrder("경계키워드", "최근키워드");
	}

	@Test
	@DisplayName("반환값이_실제_삭제_건수와_같다")
	void deleteBySearchedAtBefore_returnsDeletedCount() {
		Member member = saveMember();
		LocalDateTime threshold = LocalDateTime.now().minusDays(30).truncatedTo(ChronoUnit.SECONDS);

		saveSearch(member, "삭제1", threshold.minusDays(1));
		saveSearch(member, "삭제2", threshold.minusDays(2));
		saveSearch(member, "유지", threshold.plusDays(1));

		int deleted = recentSearchRepository.deleteBySearchedAtBefore(threshold);

		assertThat(deleted).isEqualTo(2);
	}

	@Test
	@DisplayName("같은_기준으로_다시_실행하면_예외없이_0을_반환한다")
	void deleteBySearchedAtBefore_idempotentReturnsZero() {
		Member member = saveMember();
		LocalDateTime threshold = LocalDateTime.now().minusDays(30).truncatedTo(ChronoUnit.SECONDS);

		saveSearch(member, "삭제대상", threshold.minusDays(1));
		recentSearchRepository.deleteBySearchedAtBefore(threshold);

		assertThatCode(() -> {
			int second = recentSearchRepository.deleteBySearchedAtBefore(threshold);
			assertThat(second).isEqualTo(0);
		}).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("삭제_대상이_여러건이어도_SELECT없이_DELETE_1회로_처리된다")
	void deleteBySearchedAtBefore_issuesSingleBulkDelete() {
		Member member = saveMember();
		LocalDateTime threshold = LocalDateTime.now().minusDays(30).truncatedTo(ChronoUnit.SECONDS);

		saveSearch(member, "삭제A", threshold.minusDays(1));
		saveSearch(member, "삭제B", threshold.minusDays(2));
		saveSearch(member, "삭제C", threshold.minusDays(3));

		Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
		stats.clear();

		recentSearchRepository.deleteBySearchedAtBefore(threshold);

		// 벌크 DELETE 1회 — SELECT(조회) 없이 SQL 준비문이 정확히 1개
		assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
		assertThat(stats.getEntityDeleteCount()).isEqualTo(0);
	}
}
