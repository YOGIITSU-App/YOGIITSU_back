package com.YOGIITSU.service;

import com.YOGIITSU.entity.Member;
import com.YOGIITSU.exception.validation.InvalidArgumentException;
import com.YOGIITSU.repository.MemberRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 소셜 로그인 가입 처리(UserService.processOAuthUser) 검증
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

	private static final String EMAIL = "social@example.com";

	@Mock
	private MemberRepository memberRepository;

	@Mock
	private PasswordEncoder passwordEncoder;

	@InjectMocks
	private UserService userService;

	private Member existingMember(String provider) {
		return Member.builder()
			.id(7L)
			.memberId(provider + "_abcd1234")
			.email(EMAIL)
			.userName("기존회원")
			.password("encoded")
			.role("USER")
			.provider(provider)
			.joinAt(LocalDateTime.of(2026, 1, 1, 0, 0))
			.build();
	}

	@Test
	@DisplayName("가입되지_않은_이메일이면_소셜_회원을_새로_생성")
	void processOAuthUser_createsNewMember() {
		when(memberRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(passwordEncoder.encode(anyString())).thenReturn("encoded-random");
		when(memberRepository.save(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

		Member result = userService.processOAuthUser("google", EMAIL, "홍길동");

		ArgumentCaptor<Member> saved = ArgumentCaptor.forClass(Member.class);
		verify(memberRepository).save(saved.capture());
		Member member = saved.getValue();

		assertThat(result).isSameAs(member);
		assertThat(member.getEmail()).isEqualTo(EMAIL);
		assertThat(member.getUserName()).isEqualTo("홍길동");
		assertThat(member.getProvider()).isEqualTo("google");
		assertThat(member.getRole()).isEqualTo("USER");
		assertThat(member.getJoinAt()).isNotNull();
		// 로그인 ID는 "provider_무작위8자" 형식
		assertThat(member.getMemberId()).matches("google_[0-9a-f]{8}");
	}

	@Test
	@DisplayName("신규_소셜_회원의_비밀번호는_무작위_값을_암호화해서_저장")
	void processOAuthUser_storesEncodedRandomPassword() {
		when(memberRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(passwordEncoder.encode(anyString())).thenReturn("encoded-random");
		when(memberRepository.save(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

		Member result = userService.processOAuthUser("kakao", EMAIL, "닉네임");

		ArgumentCaptor<String> raw = ArgumentCaptor.forClass(String.class);
		verify(passwordEncoder).encode(raw.capture());

		// 평문이 아니라 인코더가 돌려준 값이 저장된다
		assertThat(result.getPassword()).isEqualTo("encoded-random");
		assertThat(raw.getValue()).isNotBlank().isNotEqualTo(result.getPassword());
		// 추측 가능한 값(이메일, 로그인 ID)을 비밀번호 원문으로 쓰지 않는다
		assertThat(raw.getValue()).doesNotContain(EMAIL).isNotEqualTo(result.getMemberId());
	}

	@Test
	@DisplayName("신규_가입마다_로그인_ID가_다르게_생성")
	void processOAuthUser_generatesDistinctMemberIds() {
		when(memberRepository.findByEmail(anyString())).thenReturn(Optional.empty());
		when(passwordEncoder.encode(anyString())).thenReturn("encoded-random");
		when(memberRepository.save(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

		Member first = userService.processOAuthUser("apple", "a@example.com", "A");
		Member second = userService.processOAuthUser("apple", "b@example.com", "B");

		assertThat(first.getMemberId()).isNotEqualTo(second.getMemberId());
	}

	@Test
	@DisplayName("같은_provider로_가입된_이메일이면_기존_회원을_그대로_반환")
	void processOAuthUser_returnsExistingMemberForSameProvider() {
		Member existing = existingMember("google");
		when(memberRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

		Member result = userService.processOAuthUser("google", EMAIL, "바뀐이름");

		assertThat(result).isSameAs(existing);
		// 기존 회원 정보는 덮어쓰지 않는다
		assertThat(result.getUserName()).isEqualTo("기존회원");
		verify(memberRepository, never()).save(any());
		verify(passwordEncoder, never()).encode(anyString());
	}

	@Test
	@DisplayName("다른_provider로_가입된_이메일이면_예외")
	void processOAuthUser_rejectsDifferentProvider() {
		when(memberRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existingMember("kakao")));

		assertThatThrownBy(() -> userService.processOAuthUser("google", EMAIL, "홍길동"))
			.isInstanceOf(InvalidArgumentException.class)
			.hasMessageContaining("kakao");

		verify(memberRepository, never()).save(any());
	}
}
