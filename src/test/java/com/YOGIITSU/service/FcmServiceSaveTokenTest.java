package com.YOGIITSU.service;

import com.YOGIITSU.dto.RequestDto.FcmTokenRequestDto;
import com.YOGIITSU.entity.FcmToken;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.exception.user.MemberNotFoundException;
import com.YOGIITSU.repository.FcmTokenRepository;
import com.YOGIITSU.repository.MemberRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FcmServiceSaveTokenTest {

	private static final String TOKEN = "device-token";

	@Mock
	private FcmTokenRepository fcmTokenRepository;

	@Mock
	private MemberRepository memberRepository;

	@InjectMocks
	private FcmService fcmService;

	private Member member(Long id) {
		return Member.builder().id(id).memberId("user" + id).build();
	}

	private FcmTokenRequestDto request() {
		FcmTokenRequestDto dto = mock(FcmTokenRequestDto.class);
		when(dto.getToken()).thenReturn(TOKEN);
		return dto;
	}

	@Test
	@DisplayName("새_토큰_등록")
	void saveToken_new() {
		Member member = member(1L);
		when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
		when(fcmTokenRepository.findByToken(TOKEN)).thenReturn(Optional.empty());

		fcmService.saveToken(request(), 1L);

		ArgumentCaptor<FcmToken> captor = ArgumentCaptor.forClass(FcmToken.class);
		verify(fcmTokenRepository).saveAndFlush(captor.capture());
		assertEquals(TOKEN, captor.getValue().getToken());
		assertSame(member, captor.getValue().getMember());
	}

	@Test
	@DisplayName("같은_회원의_기존_토큰이면_변경_없음")
	void saveToken_sameMember() {
		when(memberRepository.findById(1L)).thenReturn(Optional.of(member(1L)));
		when(fcmTokenRepository.findByToken(TOKEN))
			.thenReturn(Optional.of(FcmToken.builder().member(member(1L)).token(TOKEN).build()));

		fcmService.saveToken(request(), 1L);

		verify(fcmTokenRepository, never()).save(any());
		verify(fcmTokenRepository, never()).saveAndFlush(any());
	}

	@Test
	@DisplayName("다른_회원에게_귀속된_토큰이면_현재_회원으로_갱신")
	void saveToken_reassignToCurrentMember() {
		Member current = member(2L);
		FcmToken existing = FcmToken.builder().member(member(1L)).token(TOKEN).build();
		when(memberRepository.findById(2L)).thenReturn(Optional.of(current));
		when(fcmTokenRepository.findByToken(TOKEN)).thenReturn(Optional.of(existing));

		fcmService.saveToken(request(), 2L);

		assertSame(current, existing.getMember());
		verify(fcmTokenRepository).save(existing);
		verify(fcmTokenRepository, never()).saveAndFlush(any());
	}

	@Test
	@DisplayName("회원_귀속이_없는_토큰이면_현재_회원으로_갱신")
	void saveToken_assignWhenOwnerMissing() {
		Member current = member(2L);
		FcmToken existing = FcmToken.builder().member(null).token(TOKEN).build();
		when(memberRepository.findById(2L)).thenReturn(Optional.of(current));
		when(fcmTokenRepository.findByToken(TOKEN)).thenReturn(Optional.of(existing));

		fcmService.saveToken(request(), 2L);

		assertSame(current, existing.getMember());
		verify(fcmTokenRepository).save(existing);
	}

	@Test
	@DisplayName("동시_등록으로_유니크_제약_위반이_나도_성공_처리")
	void saveToken_concurrentDuplicate() {
		FcmToken savedByOtherRequest = FcmToken.builder().member(member(1L)).token(TOKEN).build();
		when(memberRepository.findById(1L)).thenReturn(Optional.of(member(1L)));
		when(fcmTokenRepository.findByToken(TOKEN))
			.thenReturn(Optional.empty())
			.thenReturn(Optional.of(savedByOtherRequest));
		when(fcmTokenRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

		assertDoesNotThrow(() -> fcmService.saveToken(request(), 1L));
		verify(fcmTokenRepository, never()).save(any());
	}

	@Test
	@DisplayName("회원이_없으면_실패")
	void saveToken_memberNotFound() {
		when(memberRepository.findById(9L)).thenReturn(Optional.empty());
		FcmTokenRequestDto dto = mock(FcmTokenRequestDto.class);

		assertThrows(MemberNotFoundException.class, () -> fcmService.saveToken(dto, 9L));
		verify(fcmTokenRepository, never()).saveAndFlush(any());
	}
}
