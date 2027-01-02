package com.YOGIITSU.service;

import ch.qos.logback.classic.Level;
import com.YOGIITSU.support.LogCapture;
import com.YOGIITSU.exception.external.FcmSendException;
import com.YOGIITSU.repository.FcmTokenRepository;
import com.YOGIITSU.repository.MemberRepository;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 공지 알림 발송(FcmService.sendNoticeNotification) 검증.
 * 실제 Firebase에는 접속하지 않는다: FirebaseMessaging.getInstance()를 가짜 객체로 바꾸고,
 * 서비스가 만들어 넘긴 메시지를 붙잡아 내용을 확인한다.
 * (토큰 등록은 FcmServiceSaveTokenTest, FcmServiceSaveTokenJpaTest에서 다룬다.)
 */
@ExtendWith(MockitoExtension.class)
class FcmServiceSendNoticeTest {

	@Mock
	private FcmTokenRepository fcmTokenRepository;

	@Mock
	private MemberRepository memberRepository;

	@InjectMocks
	private FcmService fcmService;

	private MockedStatic<FirebaseMessaging> firebaseStatic;
	private FirebaseMessaging messaging;

	@BeforeEach
	void setUp() {
		messaging = mock(FirebaseMessaging.class);
		firebaseStatic = mockStatic(FirebaseMessaging.class);
		firebaseStatic.when(FirebaseMessaging::getInstance).thenReturn(messaging);
	}

	@AfterEach
	void tearDown() {
		firebaseStatic.close();
	}

	private void givenTokens(List<String> tokens) {
		when(fcmTokenRepository.findAllTokenValues()).thenReturn(tokens);
	}

	/** 모든 전송이 성공한 것으로 응답하게 하고, 서비스가 넘긴 메시지를 배치 순서대로 돌려준다. */
	private List<MulticastMessage> sendAndCapture(String title, String body, Long noticeId, int batches)
		throws Exception {
		when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(mock(BatchResponse.class));

		fcmService.sendNoticeNotification(title, body, noticeId);

		ArgumentCaptor<MulticastMessage> captor = ArgumentCaptor.forClass(MulticastMessage.class);
		verify(messaging, times(batches)).sendEachForMulticast(captor.capture());
		return captor.getAllValues();
	}

	private static String bodyOf(MulticastMessage message) {
		Object notification = ReflectionTestUtils.getField(message, "notification");
		return (String) ReflectionTestUtils.getField(notification, "body");
	}

	private static String titleOf(MulticastMessage message) {
		Object notification = ReflectionTestUtils.getField(message, "notification");
		return (String) ReflectionTestUtils.getField(notification, "title");
	}

	@SuppressWarnings("unchecked")
	private static List<String> tokensOf(MulticastMessage message) {
		return (List<String>) ReflectionTestUtils.getField(message, "tokens");
	}

	@SuppressWarnings("unchecked")
	private static Map<String, String> dataOf(MulticastMessage message) {
		return (Map<String, String>) ReflectionTestUtils.getField(message, "data");
	}

	private static SendResponse success() {
		SendResponse response = mock(SendResponse.class);
		when(response.isSuccessful()).thenReturn(true);
		return response;
	}

	private static SendResponse failure(MessagingErrorCode errorCode) {
		FirebaseMessagingException exception = mock(FirebaseMessagingException.class);
		when(exception.getMessagingErrorCode()).thenReturn(errorCode);
		SendResponse response = mock(SendResponse.class);
		when(response.isSuccessful()).thenReturn(false);
		when(response.getException()).thenReturn(exception);
		return response;
	}

	@Test
	@DisplayName("등록된_토큰이_없으면_발송하지_않음")
	void noTokens_skipsSending() {
		givenTokens(List.of());

		fcmService.sendNoticeNotification("제목", "본문", 1L);

		firebaseStatic.verifyNoInteractions();
		verify(fcmTokenRepository, never()).deleteByToken(anyString());
	}

	@Test
	@DisplayName("제목_본문_공지ID와_대상_토큰을_담아_발송")
	void sendsTitleBodyNoticeIdAndTokens() throws Exception {
		givenTokens(List.of("token-a", "token-b"));

		List<MulticastMessage> sent = sendAndCapture("휴강 안내", "오늘 수업은 휴강입니다.", 42L, 1);

		MulticastMessage message = sent.get(0);
		assertThat(titleOf(message)).isEqualTo("휴강 안내");
		assertThat(bodyOf(message)).isEqualTo("오늘 수업은 휴강입니다.");
		assertThat(tokensOf(message)).containsExactly("token-a", "token-b");
		assertThat(dataOf(message)).containsEntry("noticeId", "42").containsEntry("type", "NOTICE");
	}

	@Test
	@DisplayName("본문이_900자를_넘으면_앞_900자만_발송")
	void bodyLongerThan900_isTruncated() throws Exception {
		givenTokens(List.of("token-a"));
		String longBody = "가".repeat(900) + "나".repeat(100);

		List<MulticastMessage> sent = sendAndCapture("제목", longBody, 1L, 1);

		assertThat(bodyOf(sent.get(0))).hasSize(900).isEqualTo("가".repeat(900));
	}

	@Test
	@DisplayName("본문이_정확히_900자면_자르지_않음")
	void bodyOfExactly900_isNotTruncated() throws Exception {
		givenTokens(List.of("token-a"));
		String body = "가".repeat(899) + "끝";

		List<MulticastMessage> sent = sendAndCapture("제목", body, 1L, 1);

		assertThat(bodyOf(sent.get(0))).isEqualTo(body);
	}

	@Test
	@DisplayName("본문이_null이어도_발송")
	void nullBody_isSent() throws Exception {
		givenTokens(List.of("token-a"));

		List<MulticastMessage> sent = sendAndCapture("제목", null, 1L, 1);

		assertThat(bodyOf(sent.get(0))).isNull();
	}

	@Test
	@DisplayName("토큰이_500개를_넘으면_500개씩_나눠_발송")
	void tokensAreSentInBatchesOf500() throws Exception {
		List<String> tokens = IntStream.range(0, 501).mapToObj(i -> "token-" + i).toList();
		givenTokens(tokens);

		List<MulticastMessage> sent = sendAndCapture("제목", "본문", 1L, 2);

		assertThat(tokensOf(sent.get(0))).hasSize(500).startsWith("token-0").endsWith("token-499");
		assertThat(tokensOf(sent.get(1))).containsExactly("token-500");
	}

	@Test
	@DisplayName("만료된_토큰_응답을_받으면_그_토큰만_삭제")
	void unregisteredTokenIsDeleted() throws Exception {
		givenTokens(List.of("token-ok", "token-expired", "token-other-error"));
		SendResponse ok = success();
		SendResponse expired = failure(MessagingErrorCode.UNREGISTERED);
		SendResponse otherError = failure(MessagingErrorCode.INTERNAL);
		BatchResponse batchResponse = mock(BatchResponse.class);
		when(batchResponse.getResponses()).thenReturn(List.of(ok, expired, otherError));
		when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(batchResponse);

		fcmService.sendNoticeNotification("제목", "본문", 1L);

		verify(fcmTokenRepository).deleteByToken("token-expired");
		verify(fcmTokenRepository, never()).deleteByToken("token-ok");
		verify(fcmTokenRepository, never()).deleteByToken("token-other-error");
	}

	@Test
	@DisplayName("오류_코드가_없는_실패_응답은_토큰을_삭제하지_않음")
	void failureWithoutErrorCode_keepsToken() throws Exception {
		givenTokens(List.of("token-a"));
		SendResponse unknown = failure(null);
		BatchResponse batchResponse = mock(BatchResponse.class);
		when(batchResponse.getResponses()).thenReturn(List.of(unknown));
		when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(batchResponse);

		fcmService.sendNoticeNotification("제목", "본문", 1L);

		verify(fcmTokenRepository, never()).deleteByToken(anyString());
	}

	@Test
	@DisplayName("발송_호출이_실패하면_FcmSendException으로_바꿔_던짐")
	void sendFailure_isWrapped() throws Exception {
		givenTokens(List.of("token-a"));
		when(messaging.sendEachForMulticast(any(MulticastMessage.class)))
			.thenThrow(new IllegalStateException("firebase down"));

		assertThatThrownBy(() -> fcmService.sendNoticeNotification("제목", "본문", 1L))
			.isInstanceOf(FcmSendException.class);
	}

	@Test
	@DisplayName("한_배치가_실패해도_나머지_배치는_계속_발송")
	void oneBatchFails_othersAreStillSent() throws Exception {
		givenTokens(IntStream.range(0, 1200).mapToObj(i -> "token-" + i).toList());
		when(messaging.sendEachForMulticast(any(MulticastMessage.class)))
			.thenReturn(mock(BatchResponse.class))
			.thenThrow(new IllegalStateException("firebase timeout"))
			.thenReturn(mock(BatchResponse.class));

		assertThatCode(() -> fcmService.sendNoticeNotification("제목", "본문", 1L))
			.doesNotThrowAnyException();

		ArgumentCaptor<MulticastMessage> captor = ArgumentCaptor.forClass(MulticastMessage.class);
		verify(messaging, times(3)).sendEachForMulticast(captor.capture());
		assertThat(tokensOf(captor.getAllValues().get(2))).hasSize(200).startsWith("token-1000");
	}

	@Test
	@DisplayName("모든_배치가_실패하면_FcmSendException")
	void allBatchesFail_throws() throws Exception {
		givenTokens(IntStream.range(0, 501).mapToObj(i -> "token-" + i).toList());
		when(messaging.sendEachForMulticast(any(MulticastMessage.class)))
			.thenThrow(new IllegalStateException("firebase down"));

		assertThatThrownBy(() -> fcmService.sendNoticeNotification("제목", "본문", 1L))
			.isInstanceOf(FcmSendException.class);
		// 첫 배치에서 멈추지 않고 두 배치 모두 시도한다.
		verify(messaging, times(2)).sendEachForMulticast(any(MulticastMessage.class));
	}

	@Test
	@DisplayName("비동기_발송은_실패해도_예외를_밖으로_던지지_않음")
	void asyncSend_swallowsFailure() throws Exception {
		givenTokens(List.of("token-a"));
		when(messaging.sendEachForMulticast(any(MulticastMessage.class)))
			.thenThrow(new IllegalStateException("firebase down"));

		assertThatCode(() -> fcmService.sendNoticeNotificationAsync("제목", "본문", 1L))
			.doesNotThrowAnyException();
		verify(messaging).sendEachForMulticast(any(MulticastMessage.class));
	}

	@Test
	@DisplayName("비동기_발송이_전부_실패하면_ERROR_로그로_남겨_오류_알림이_가게_함")
	void asyncTotalFailure_logsError() throws Exception {
		givenTokens(List.of("token-a"));
		when(messaging.sendEachForMulticast(any(MulticastMessage.class)))
			.thenThrow(new IllegalStateException("firebase down"));

		try (LogCapture logs = LogCapture.of(FcmService.class)) {
			fcmService.sendNoticeNotificationAsync("제목", "본문", 1L);

			assertThat(logs.events(Level.ERROR)).singleElement()
				.satisfies(e -> assertThat(e.getFormattedMessage()).contains("FCM 알림 전송 실패", "noticeId=1"));
		}
	}

	@Test
	@DisplayName("일부_배치만_실패해도_ERROR_로그를_남김")
	void partialFailure_logsError() throws Exception {
		givenTokens(IntStream.range(0, 501).mapToObj(i -> "token-" + i).toList());
		when(messaging.sendEachForMulticast(any(MulticastMessage.class)))
			.thenReturn(mock(BatchResponse.class))
			.thenThrow(new IllegalStateException("firebase timeout"));

		try (LogCapture logs = LogCapture.of(FcmService.class)) {
			fcmService.sendNoticeNotification("제목", "본문", 1L);

			assertThat(logs.events(Level.ERROR)).singleElement()
				.satisfies(e -> assertThat(e.getFormattedMessage()).contains("실패 1/2 배치"));
		}
	}

	@Test
	@DisplayName("모든_배치가_성공하면_ERROR_로그가_없음")
	void allSuccess_noErrorLog() throws Exception {
		givenTokens(List.of("token-a"));
		when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(mock(BatchResponse.class));

		try (LogCapture logs = LogCapture.of(FcmService.class)) {
			fcmService.sendNoticeNotification("제목", "본문", 1L);

			assertThat(logs.hasError()).isFalse();
		}
	}
}
