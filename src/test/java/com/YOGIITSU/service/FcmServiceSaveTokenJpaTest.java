package com.YOGIITSU.service;

import com.YOGIITSU.dto.RequestDto.FcmTokenRequestDto;
import com.YOGIITSU.entity.FcmToken;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.repository.FcmTokenRepository;
import com.YOGIITSU.repository.MemberRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * FCM 토큰 등록을 실제 DB(H2) 트랜잭션으로 검증한다.
 * 테스트 메서드를 트랜잭션으로 감싸지 않아 서비스가 운영과 같은 트랜잭션 경계로 동작한다.
 */
@DataJpaTest(properties = {
	"spring.datasource.url=jdbc:h2:mem:fcmtoken;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"spring.datasource.driver-class-name=org.h2.Driver",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
	"spring.test.database.replace=none"
})
@Import(FcmService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FcmServiceSaveTokenJpaTest {

	@Autowired
	private FcmService fcmService;

	@Autowired
	private FcmTokenRepository fcmTokenRepository;

	@Autowired
	private MemberRepository memberRepository;

	private Member saveMember() {
		String id = "u" + UUID.randomUUID().toString().substring(0, 8);
		return memberRepository.save(Member.builder()
			.memberId(id).password("encoded").email(id + "@gmail.com").userName(id)
			.role("USER").joinAt(LocalDateTime.now()).provider("local").build());
	}

	private FcmTokenRequestDto request(String token) {
		FcmTokenRequestDto dto = mock(FcmTokenRequestDto.class);
		when(dto.getToken()).thenReturn(token);
		return dto;
	}

	private Long ownerIdOf(String token) {
		return fcmTokenRepository.findAll().stream()
			.filter(t -> t.getToken().equals(token))
			.map(FcmToken::getMember)
			.map(Member::getId)
			.findFirst().orElseThrow();
	}

	@Test
	@DisplayName("같은_토큰을_여러번_등록해도_한_건만_유지")
	void saveToken_idempotent() {
		Member member = saveMember();
		String token = "token-" + UUID.randomUUID();

		fcmService.saveToken(request(token), member.getId());
		assertDoesNotThrow(() -> fcmService.saveToken(request(token), member.getId()));

		assertEquals(1, fcmTokenRepository.findAll().stream().filter(t -> t.getToken().equals(token)).count());
		assertEquals(member.getId(), ownerIdOf(token));
	}

	@Test
	@DisplayName("다른_계정으로_로그인하면_토큰_귀속이_갱신됨")
	void saveToken_reassign() {
		Member first = saveMember();
		Member second = saveMember();
		String token = "token-" + UUID.randomUUID();

		fcmService.saveToken(request(token), first.getId());
		fcmService.saveToken(request(token), second.getId());

		assertEquals(1, fcmTokenRepository.findAll().stream().filter(t -> t.getToken().equals(token)).count());
		assertEquals(second.getId(), ownerIdOf(token));
	}
}
