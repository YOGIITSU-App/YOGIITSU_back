package com.YOGIITSU.service;

import com.YOGIITSU.dto.RequestDto.PasswordResetRequestDto;
import com.YOGIITSU.exception.auth.EmailVerificationNotApprovedException;
import com.YOGIITSU.exception.auth.InvalidLoginException;
import com.YOGIITSU.dto.ResponseDto.TokenResponseDto;
import com.YOGIITSU.entity.EmailMessage;
import com.YOGIITSU.entity.EmailPurpose;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.exception.system.SystemException;
import com.YOGIITSU.exception.user.MemberNotFoundException;
import com.YOGIITSU.exception.user.PasswordMismatchException;
import com.YOGIITSU.exception.user.PasswordNotEqualsException;
import com.YOGIITSU.exception.user.SamePasswordException;
import com.YOGIITSU.jwt.CustomUserDetails;
import com.YOGIITSU.jwt.JwtTokenProvider;
import com.YOGIITSU.repository.EmailMessageRepository;
import com.YOGIITSU.repository.MemberRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

	@Mock
	private AuthenticationManagerBuilder authenticationManagerBuilder;
	@Mock
	private com.YOGIITSU.repository.FavoriteRepository favoriteRepository;
	@Mock
	private com.YOGIITSU.repository.RecentSearchRepository recentSearchRepository;
	@Mock
	private com.YOGIITSU.repository.FcmTokenRepository fcmTokenRepository;
	@Mock
	private com.YOGIITSU.repository.NoticeRepository noticeRepository;
	@Mock
	private com.YOGIITSU.security.AttemptLimiter attemptLimiter;
	@Mock
	private AuthenticationManager authenticationManager;
	@Mock
	private JwtTokenProvider jwtTokenProvider;
	@Mock
	private Authentication authentication;

	@Mock
	private MemberRepository memberRepository;
	@Mock
	private PasswordEncoder passwordEncoder;
	@Mock
	private EmailMessageRepository emailMessageRepository;

	@InjectMocks
	private MemberService memberService;

	@DisplayName("로그인_성공")
	@Test
	void login_success() {
		// given
		String memberId = "user1";
		String password = "pass1";

		List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_USER"));

		CustomUserDetails userDetails = new CustomUserDetails(
			1L, memberId, "박소미", "test@email.com", "", "USER", authorities
		);

		when(authenticationManagerBuilder.getObject()).thenReturn(authenticationManager);
		when(authenticationManager.authenticate(any())).thenReturn(authentication);
		when(authentication.getPrincipal()).thenReturn(userDetails);
		when(jwtTokenProvider.generateToken(any())).thenReturn(
			TokenResponseDto.builder()
				.accessToken("access")
				.refreshToken("refresh")
				.build()
		);

		// when
		ResponseEntity<Map<String, Object>> response = memberService.login(memberId, password);

		// then
		assertEquals("로그인 성공", response.getBody().get("message"));
		assertEquals(1L, response.getBody().get("userId"));
		assertEquals("USER", response.getBody().get("role"));
	}

	@DisplayName("로그인_실패")
	@Test
	void login_fail_invalid() {
		// given
		when(authenticationManagerBuilder.getObject()).thenReturn(authenticationManager);
		when(authenticationManager.authenticate(any()))
			.thenThrow(new BadCredentialsException("잘못된 비밀번호"));

		// then
		assertThrows(InvalidLoginException.class, () ->
			memberService.login("wrong", "wrong"));
	}

	@DisplayName("이메일로아이디찾기_성공")
	@Test
	void findIdByEmail_success() {
		// given
		String email = "test@email.com";
		String memberId = "user1";
		Member member = createDummyMember(memberId, email);

		when(memberRepository.findByEmail(email)).thenReturn(Optional.of(member));
		com.YOGIITSU.entity.EmailMessage verified = com.YOGIITSU.entity.EmailMessage.builder()
			.email(email).code("123456").isApproved(true)
			.purpose(com.YOGIITSU.entity.EmailPurpose.FIND_ID)
			.expiresAt(java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")).plusMinutes(5))
			.build();
		when(emailMessageRepository.findByEmailAndIsApprovedTrue(email)).thenReturn(Optional.of(verified));

		// when
		String result = memberService.findIdByEmail(email);

		// then: 인증 완료 시 전체 아이디 반환 후 인증 정보 삭제
		assertEquals(memberId, result);
		verify(memberRepository).findByEmail(email);
		verify(emailMessageRepository).delete(verified);
	}

	@DisplayName("이메일로아이디찾기_미인증시_마스킹")
	@Test
	void findIdByEmail_notVerified_masked() {
		String email = "test@email.com";
		when(memberRepository.findByEmail(email)).thenReturn(Optional.of(createDummyMember("user1234", email)));
		when(emailMessageRepository.findByEmailAndIsApprovedTrue(email)).thenReturn(Optional.empty());

		String result = memberService.findIdByEmail(email);

		assertEquals("us******", result);
		verify(emailMessageRepository, never()).delete(any());
	}

	@DisplayName("이메일로아이디찾기_다른용도_인증이면_마스킹")
	@Test
	void findIdByEmail_otherPurpose_masked() {
		String email = "test@email.com";
		when(memberRepository.findByEmail(email)).thenReturn(Optional.of(createDummyMember("user1234", email)));
		com.YOGIITSU.entity.EmailMessage signup = com.YOGIITSU.entity.EmailMessage.builder()
			.email(email).code("123456").isApproved(true)
			.purpose(com.YOGIITSU.entity.EmailPurpose.SIGNUP)
			.expiresAt(java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")).plusMinutes(5))
			.build();
		when(emailMessageRepository.findByEmailAndIsApprovedTrue(email)).thenReturn(Optional.of(signup));

		assertEquals("us******", memberService.findIdByEmail(email));
		verify(emailMessageRepository, never()).delete(any());
	}

	@DisplayName("이메일로아이디찾기_만료된_인증이면_마스킹")
	@Test
	void findIdByEmail_expired_masked() {
		String email = "test@email.com";
		when(memberRepository.findByEmail(email)).thenReturn(Optional.of(createDummyMember("user1234", email)));
		com.YOGIITSU.entity.EmailMessage expired = com.YOGIITSU.entity.EmailMessage.builder()
			.email(email).code("123456").isApproved(true)
			.purpose(com.YOGIITSU.entity.EmailPurpose.FIND_ID)
			.expiresAt(java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")).minusMinutes(1))
			.build();
		when(emailMessageRepository.findByEmailAndIsApprovedTrue(email)).thenReturn(Optional.of(expired));

		assertEquals("us******", memberService.findIdByEmail(email));
	}

	@DisplayName("이메일로아이디찾기_실패_이메일없음")
	@Test
	void findIdByEmail_fail_emailNotFound() {
		// given
		String email = "notfound@email.com";

		when(memberRepository.findByEmail(email)).thenReturn(Optional.empty());

		// when
		String result = memberService.findIdByEmail(email);

		// then
		assertNull(result);
		verify(memberRepository).findByEmail(email);
	}

	@DisplayName("회원탈퇴_성공")
	@Test
	void deleteMember_success() {
		// given
		String memberId = "user1";
		Member member = createDummyMember(memberId, "test@email.com");

		when(memberRepository.findByMemberId(memberId)).thenReturn(Optional.of(member));
		when(memberRepository.existsByMemberId(memberId)).thenReturn(false);
		doNothing().when(memberRepository).delete(member);

		// when
		assertDoesNotThrow(() -> memberService.deleteMember(memberId));

		// then
		verify(memberRepository).findByMemberId(memberId);
		verify(memberRepository).delete(member);
		verify(memberRepository).existsByMemberId(memberId);

		// 회원 삭제 전에 연관 데이터를 먼저 삭제한다
		org.mockito.InOrder order = inOrder(favoriteRepository, recentSearchRepository, fcmTokenRepository,
			emailMessageRepository, memberRepository);
		order.verify(favoriteRepository).deleteAllByMember(member);
		order.verify(recentSearchRepository).deleteAllByMember(member);
		order.verify(fcmTokenRepository).deleteAllByMember(member);
		order.verify(emailMessageRepository).deleteByEmail("test@email.com");
		order.verify(memberRepository).delete(member);
	}

	@DisplayName("회원탈퇴_실패_작성한_공지사항_있음")
	@Test
	void deleteMember_fail_hasNotices() {
		Member member = createDummyMember("admin1", "admin@email.com");
		when(memberRepository.findByMemberId("admin1")).thenReturn(Optional.of(member));
		when(noticeRepository.existsByMember(member)).thenReturn(true);

		assertThrows(com.YOGIITSU.exception.user.MemberHasNoticesException.class,
			() -> memberService.deleteMember("admin1"));

		verify(memberRepository, never()).delete(any());
		verify(favoriteRepository, never()).deleteAllByMember(any());
	}

	@DisplayName("회원탈퇴_실패_회원없음")
	@Test
	void deleteMember_fail_memberNotFound() {
		// given
		String memberId = "notfound";

		when(memberRepository.findByMemberId(memberId)).thenReturn(Optional.empty());

		// when, then
		assertThrows(MemberNotFoundException.class, () -> memberService.deleteMember(memberId));

		verify(memberRepository).findByMemberId(memberId);
		verify(memberRepository, never()).delete(any());
	}

	@DisplayName("회원탈퇴_실패_삭제실패")
	@Test
	void deleteMember_fail_deletionFailed() {
		// given
		String memberId = "user1";
		Member member = createDummyMember(memberId, "test@email.com");

		when(memberRepository.findByMemberId(memberId)).thenReturn(Optional.of(member));
		when(memberRepository.existsByMemberId(memberId)).thenReturn(true);
		doNothing().when(memberRepository).delete(member);

		// when, then
		assertThrows(SystemException.class, () -> memberService.deleteMember(memberId));

		verify(memberRepository).findByMemberId(memberId);
		verify(memberRepository).delete(member);
		verify(memberRepository).existsByMemberId(memberId);
	}

	@DisplayName("비밀번호변경_성공")
	@Test
	void changePassword_success() {
		// given
		String memberId = "user1";
		String oldPassword = "oldPassword";
		String newPassword = "newPass12!";
		String confirmPassword = "newPass12!";
		Member member = createDummyMember(memberId, "test@email.com");
		member.changePassword(oldPassword);

		when(memberRepository.findByMemberId(memberId)).thenReturn(Optional.of(member));
		EmailMessage verified = createPasswordChangeVerification("test@email.com", 5);
		when(emailMessageRepository.findByEmailAndIsApprovedTrue("test@email.com")).thenReturn(Optional.of(verified));
		when(passwordEncoder.matches(newPassword, oldPassword)).thenReturn(false);
		when(passwordEncoder.encode(newPassword)).thenReturn("encodedNewPassword");
		when(memberRepository.save(member)).thenReturn(member);

		// when
		assertDoesNotThrow(() -> memberService.changePassword(memberId, newPassword, confirmPassword));

		// then
		verify(memberRepository).findByMemberId(memberId);
		verify(passwordEncoder).matches(newPassword, oldPassword);
		verify(passwordEncoder).encode(newPassword);
		verify(memberRepository).save(member);
	}

	@DisplayName("비밀번호변경_실패_비밀번호불일치")
	@Test
	void changePassword_fail_passwordNotEquals() {
		// given
		String memberId = "user1";
		String newPassword = "newPass12!";
		String confirmPassword = "differentPassword";

		// when, then
		assertThrows(PasswordNotEqualsException.class,
			() -> memberService.changePassword(memberId, newPassword, confirmPassword));

		verify(memberRepository, never()).findByMemberId(any());
	}

	@DisplayName("비밀번호변경_실패_회원없음")
	@Test
	void changePassword_fail_memberNotFound() {
		// given
		String memberId = "notfound";
		String newPassword = "newPass12!";
		String confirmPassword = "newPass12!";

		when(memberRepository.findByMemberId(memberId)).thenReturn(Optional.empty());

		// when, then
		assertThrows(MemberNotFoundException.class,
			() -> memberService.changePassword(memberId, newPassword, confirmPassword));

		verify(memberRepository).findByMemberId(memberId);
		verify(passwordEncoder, never()).encode(any());
	}

	@DisplayName("비밀번호변경_실패_같은비밀번호")
	@Test
	void changePassword_fail_samePassword() {
		// given
		String memberId = "user1";
		String oldPassword = "oldPassword";
		String newPassword = "oldPassword";
		String confirmPassword = "oldPassword";
		Member member = createDummyMember(memberId, "test@email.com");
		member.changePassword(oldPassword);

		when(memberRepository.findByMemberId(memberId)).thenReturn(Optional.of(member));
		when(emailMessageRepository.findByEmailAndIsApprovedTrue("test@email.com"))
			.thenReturn(Optional.of(createPasswordChangeVerification("test@email.com", 5)));
		when(passwordEncoder.matches(newPassword, oldPassword)).thenReturn(true);

		// when, then
		assertThrows(SamePasswordException.class,
			() -> memberService.changePassword(memberId, newPassword, confirmPassword));

		verify(memberRepository).findByMemberId(memberId);
		verify(passwordEncoder).matches(newPassword, oldPassword);
		verify(passwordEncoder, never()).encode(any());
	}

	private EmailMessage createPasswordChangeVerification(String email, int expiresInMinutes) {
		return EmailMessage.builder()
			.id(2L).email(email).code("123456").isApproved(true)
			.expiresAt(LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")).plusMinutes(expiresInMinutes))
			.purpose(EmailPurpose.EMAIL_CHANGE_OLD)
			.build();
	}

	@DisplayName("비밀번호변경_실패_이메일인증없음")
	@Test
	void changePassword_fail_notVerified() {
		Member member = createDummyMember("user1", "test@email.com");
		when(memberRepository.findByMemberId("user1")).thenReturn(Optional.of(member));
		when(emailMessageRepository.findByEmailAndIsApprovedTrue("test@email.com")).thenReturn(Optional.empty());

		assertThrows(EmailVerificationNotApprovedException.class,
			() -> memberService.changePassword("user1", "newPass12!", "newPass12!"));
		verify(passwordEncoder, never()).encode(any());
	}

	@DisplayName("비밀번호변경_실패_다른용도_인증")
	@Test
	void changePassword_fail_otherPurposeVerification() {
		Member member = createDummyMember("user1", "test@email.com");
		when(memberRepository.findByMemberId("user1")).thenReturn(Optional.of(member));
		when(emailMessageRepository.findByEmailAndIsApprovedTrue("test@email.com"))
			.thenReturn(Optional.of(createDummyEmailMessage("test@email.com", true))); // FIND_PASSWORD 용도

		assertThrows(EmailVerificationNotApprovedException.class,
			() -> memberService.changePassword("user1", "newPass12!", "newPass12!"));
		verify(passwordEncoder, never()).encode(any());
	}

	@DisplayName("비밀번호변경_실패_만료된_인증")
	@Test
	void changePassword_fail_expiredVerification() {
		Member member = createDummyMember("user1", "test@email.com");
		when(memberRepository.findByMemberId("user1")).thenReturn(Optional.of(member));
		when(emailMessageRepository.findByEmailAndIsApprovedTrue("test@email.com"))
			.thenReturn(Optional.of(createPasswordChangeVerification("test@email.com", -1)));

		assertThrows(com.YOGIITSU.exception.auth.VerificationCodeExpiredException.class,
			() -> memberService.changePassword("user1", "newPass12!", "newPass12!"));
		verify(passwordEncoder, never()).encode(any());
	}

	@DisplayName("비밀번호변경_실패_형식불일치")
	@Test
	void changePassword_fail_invalidFormat() {
		Member member = createDummyMember("user1", "test@email.com");
		when(memberRepository.findByMemberId("user1")).thenReturn(Optional.of(member));
		when(emailMessageRepository.findByEmailAndIsApprovedTrue("test@email.com"))
			.thenReturn(Optional.of(createPasswordChangeVerification("test@email.com", 5)));

		assertThrows(com.YOGIITSU.exception.validation.InvalidPasswordFormatException.class,
			() -> memberService.changePassword("user1", "1", "1"));
		verify(passwordEncoder, never()).encode(any());
	}

	@DisplayName("비밀번호재설정_실패_형식불일치")
	@Test
	void resetPasswordAfterEmailVerification_fail_invalidFormat() {
		String email = "test@email.com";
		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.of(createDummyEmailMessage(email, true)));
		when(memberRepository.findByEmail(email)).thenReturn(Optional.of(createDummyMember("user1", email)));

		assertThrows(com.YOGIITSU.exception.validation.InvalidPasswordFormatException.class,
			() -> memberService.resetPasswordAfterEmailVerification(new PasswordResetRequestDto(email, "1", "1")));
		verify(passwordEncoder, never()).encode(any());
	}

	@DisplayName("비밀번호재설정_성공")
	@Test
	void resetPasswordAfterEmailVerification_success() {
		// given
		String email = "test@email.com";
		String oldPassword = "oldPassword";
		String newPassword = "newPass12!";
		String confirmPassword = "newPass12!";
		PasswordResetRequestDto requestDto = new PasswordResetRequestDto(email, newPassword, confirmPassword);

		EmailMessage emailMessage = createDummyEmailMessage(email, true);
		Member member = createDummyMember("user1", email);
		member.changePassword(oldPassword);

		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.of(emailMessage));
		when(memberRepository.findByEmail(email)).thenReturn(Optional.of(member));
		when(passwordEncoder.matches(newPassword, oldPassword)).thenReturn(false);
		when(passwordEncoder.encode(newPassword)).thenReturn("encodedNewPassword");
		when(memberRepository.save(member)).thenReturn(member);
		doNothing().when(emailMessageRepository).delete(emailMessage);

		// when
		assertDoesNotThrow(() -> memberService.resetPasswordAfterEmailVerification(requestDto));

		// then
		verify(emailMessageRepository).findByEmail(email);
		verify(memberRepository).findByEmail(email);
		verify(passwordEncoder).matches(newPassword, oldPassword);
		verify(passwordEncoder).encode(newPassword);
		verify(memberRepository).save(member);
		verify(emailMessageRepository).delete(emailMessage);
	}

	@DisplayName("비밀번호재설정_실패_이메일메시지없음")
	@Test
	void resetPasswordAfterEmailVerification_fail_emailMessageNotFound() {
		// given
		String email = "test@email.com";
		String newPassword = "newPass12!";
		String confirmPassword = "newPass12!";
		PasswordResetRequestDto requestDto = new PasswordResetRequestDto(email, newPassword, confirmPassword);

		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.empty());

		// when, then
		assertThrows(EmailVerificationNotApprovedException.class,
			() -> memberService.resetPasswordAfterEmailVerification(requestDto));

		verify(emailMessageRepository).findByEmail(email);
		verify(memberRepository, never()).findByEmail(any());
	}

	@DisplayName("비밀번호재설정_실패_인증안됨")
	@Test
	void resetPasswordAfterEmailVerification_fail_notApproved() {
		// given
		String email = "test@email.com";
		String newPassword = "newPass12!";
		String confirmPassword = "newPass12!";
		PasswordResetRequestDto requestDto = new PasswordResetRequestDto(email, newPassword, confirmPassword);

		EmailMessage emailMessage = createDummyEmailMessage(email, false);

		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.of(emailMessage));

		// when, then
		assertThrows(EmailVerificationNotApprovedException.class,
			() -> memberService.resetPasswordAfterEmailVerification(requestDto));

		verify(emailMessageRepository).findByEmail(email);
		verify(memberRepository, never()).findByEmail(any());
	}

	@DisplayName("비밀번호재설정_실패_비밀번호불일치")
	@Test
	void resetPasswordAfterEmailVerification_fail_passwordMismatch() {
		// given
		String email = "test@email.com";
		String newPassword = "newPass12!";
		String confirmPassword = "differentPassword";
		PasswordResetRequestDto requestDto = new PasswordResetRequestDto(email, newPassword, confirmPassword);

		EmailMessage emailMessage = createDummyEmailMessage(email, true);

		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.of(emailMessage));

		// when, then
		assertThrows(PasswordMismatchException.class,
			() -> memberService.resetPasswordAfterEmailVerification(requestDto));

		verify(emailMessageRepository).findByEmail(email);
		verify(memberRepository, never()).findByEmail(any());
	}

	@DisplayName("비밀번호재설정_실패_회원없음")
	@Test
	void resetPasswordAfterEmailVerification_fail_memberNotFound() {
		// given
		String email = "test@email.com";
		String newPassword = "newPass12!";
		String confirmPassword = "newPass12!";
		PasswordResetRequestDto requestDto = new PasswordResetRequestDto(email, newPassword, confirmPassword);

		EmailMessage emailMessage = createDummyEmailMessage(email, true);

		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.of(emailMessage));
		when(memberRepository.findByEmail(email)).thenReturn(Optional.empty());

		// when, then
		assertThrows(MemberNotFoundException.class,
			() -> memberService.resetPasswordAfterEmailVerification(requestDto));

		verify(emailMessageRepository).findByEmail(email);
		verify(memberRepository).findByEmail(email);
		verify(passwordEncoder, never()).encode(any());
	}

	@DisplayName("비밀번호재설정_실패_같은비밀번호")
	@Test
	void resetPasswordAfterEmailVerification_fail_samePassword() {
		// given
		String email = "test@email.com";
		String oldPassword = "oldPassword";
		String newPassword = "oldPassword";
		String confirmPassword = "oldPassword";
		PasswordResetRequestDto requestDto = new PasswordResetRequestDto(email, newPassword, confirmPassword);

		EmailMessage emailMessage = createDummyEmailMessage(email, true);
		Member member = createDummyMember("user1", email);
		member.changePassword(oldPassword);

		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.of(emailMessage));
		when(memberRepository.findByEmail(email)).thenReturn(Optional.of(member));
		when(passwordEncoder.matches(newPassword, oldPassword)).thenReturn(true);

		// when, then
		assertThrows(SamePasswordException.class,
			() -> memberService.resetPasswordAfterEmailVerification(requestDto));

		verify(emailMessageRepository).findByEmail(email);
		verify(memberRepository).findByEmail(email);
		verify(passwordEncoder).matches(newPassword, oldPassword);
		verify(passwordEncoder, never()).encode(any());
	}

	@DisplayName("전체회원수조회_성공")
	@Test
	void getMemberCount_success() {
		// given
		Long expectedCount = 100L;

		when(memberRepository.count()).thenReturn(expectedCount);

		// when
		Long result = memberService.getMemberCount();

		// then
		assertEquals(expectedCount, result);
		verify(memberRepository).count();
	}

	private Member createDummyMember(String memberId, String email) {
		return Member.builder()
			.id(1L)
			.memberId(memberId)
			.password("password")
			.email(email)
			.userName("테스트사용자")
			.role("USER")
			.joinAt(LocalDateTime.now())
			.provider("local")
			.build();
	}

	private EmailMessage createDummyEmailMessage(String email, boolean isApproved) {
		return EmailMessage.builder()
			.id(1L)
			.email(email)
			.code("123456")
			.isApproved(isApproved)
			.expiresAt(LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")).plusMinutes(5))
			.purpose(EmailPurpose.FIND_PASSWORD)
			.build();
	}

	@Test
	@DisplayName("비밀번호재설정_실패_다른용도_인증")
	void resetPasswordAfterEmailVerification_fail_otherPurpose() {
		String email = "test@email.com";
		EmailMessage signupVerified = EmailMessage.builder()
			.id(1L).email(email).code("123456").isApproved(true)
			.expiresAt(LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")).plusMinutes(5))
			.purpose(EmailPurpose.SIGNUP)
			.build();
		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.of(signupVerified));
		PasswordResetRequestDto requestDto = new PasswordResetRequestDto(email, "newPassword1!", "newPassword1!");

		assertThrows(EmailVerificationNotApprovedException.class,
			() -> memberService.resetPasswordAfterEmailVerification(requestDto));
		verify(memberRepository, never()).findByEmail(any());
	}

	@Test
	@DisplayName("비밀번호재설정_실패_만료된_인증")
	void resetPasswordAfterEmailVerification_fail_expired() {
		String email = "test@email.com";
		EmailMessage expired = EmailMessage.builder()
			.id(1L).email(email).code("123456").isApproved(true)
			.expiresAt(LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")).minusMinutes(1))
			.purpose(EmailPurpose.FIND_PASSWORD)
			.build();
		when(emailMessageRepository.findByEmail(email)).thenReturn(Optional.of(expired));
		PasswordResetRequestDto requestDto = new PasswordResetRequestDto(email, "newPassword1!", "newPassword1!");

		assertThrows(com.YOGIITSU.exception.auth.VerificationCodeExpiredException.class,
			() -> memberService.resetPasswordAfterEmailVerification(requestDto));
		verify(memberRepository, never()).findByEmail(any());
	}

	@Test
	@DisplayName("로그인_실패횟수_초과시_잠금")
	void login_fail_tooManyAttempts() {
		when(attemptLimiter.isLimited(eq("login:locked"), anyInt(), any())).thenReturn(true);

		assertThrows(com.YOGIITSU.exception.auth.TooManyRequestsException.class,
			() -> memberService.login("locked", "pw"));
		verify(authenticationManagerBuilder, never()).getObject();
	}
}
