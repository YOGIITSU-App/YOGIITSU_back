package com.YOGIITSU.service;

import com.YOGIITSU.dto.RequestDto.FcmTokenRequestDto;
import com.YOGIITSU.entity.FcmToken;
import com.YOGIITSU.entity.Member;
import com.YOGIITSU.exception.external.FcmSendException;
import com.YOGIITSU.exception.user.MemberNotFoundException;
import com.YOGIITSU.repository.FcmTokenRepository;
import com.YOGIITSU.repository.MemberRepository;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import com.google.firebase.messaging.SendResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class FcmService {

	private static final int MAX_BODY_LENGTH = 900;
	private static final int FCM_BATCH_SIZE = 500;

	private final FcmTokenRepository fcmTokenRepository;
	private final MemberRepository memberRepository;

	/**
	 * FCM 토큰 등록 (같은 요청을 여러 번 보내도 결과가 같다)
	 * - 이미 등록된 토큰이면 현재 로그인한 회원으로 귀속을 갱신한다.
	 * - 동시 요청으로 유니크 제약 위반이 발생해도 이미 등록된 것이므로 성공으로 처리한다.
	 *
	 * 메서드 전체를 하나의 트랜잭션으로 묶지 않는다. 유니크 제약 위반이 발생하면 트랜잭션이
	 * rollback-only가 되어 예외를 잡아도 커밋 시점에 실패하기 때문이다. (리포지토리 호출 단위 트랜잭션 사용)
	 */
	public void saveToken(FcmTokenRequestDto dto, Long memberId) {
		Member member = memberRepository.findById(memberId)
			.orElseThrow(() -> new MemberNotFoundException("memberId=" + memberId));

		FcmToken existing = fcmTokenRepository.findByToken(dto.getToken()).orElse(null);
		if (existing != null) {
			assignIfOwnedByOtherMember(existing, member);
			return;
		}

		try {
			fcmTokenRepository.saveAndFlush(FcmToken.builder()
				.member(member)
				.token(dto.getToken())
				.build());
		} catch (DataIntegrityViolationException e) {
			// 같은 토큰의 동시 등록 요청: 먼저 저장된 행의 귀속만 확인한다.
			fcmTokenRepository.findByToken(dto.getToken())
				.ifPresent(saved -> assignIfOwnedByOtherMember(saved, member));
		}
	}

	private void assignIfOwnedByOtherMember(FcmToken fcmToken, Member member) {
		Member owner = fcmToken.getMember();
		if (owner != null && owner.getId().equals(member.getId())) {
			return;
		}
		fcmToken.assignTo(member);
		fcmTokenRepository.save(fcmToken);
	}

	@Async
	public void sendNoticeNotificationAsync(String title, String body, Long noticeId) {
		try {
			sendNoticeNotification(title, body, noticeId);
		} catch (Throwable t) {
			// 공지는 저장되었지만 푸시가 나가지 않은 장애이므로 ERROR로 남겨 오류 알림이 가게 한다.
			log.error("FCM 알림 전송 실패 (공지는 저장됨) noticeId={}", noticeId, t);
		}
	}

	@Transactional(readOnly = true)
	public void sendNoticeNotification(String title, String body, Long noticeId) {
		List<String> tokens = fcmTokenRepository.findAllTokenValues();
		if (tokens.isEmpty()) {
			log.info("FCM 알림 전송 대상 토큰 없음 - noticeId={}", noticeId);
			return;
		}

		String truncatedBody = body != null && body.length() > MAX_BODY_LENGTH
			? body.substring(0, MAX_BODY_LENGTH)
			: body;

		Notification notification = Notification.builder()
			.setTitle(title)
			.setBody(truncatedBody)
			.build();

		// 한 배치가 실패해도 나머지 배치는 계속 발송한다.
		int totalBatches = 0;
		int failedBatches = 0;
		Exception lastFailure = null;

		for (int i = 0; i < tokens.size(); i += FCM_BATCH_SIZE) {
			totalBatches++;
			List<String> batch = tokens.subList(i, Math.min(i + FCM_BATCH_SIZE, tokens.size()));
			MulticastMessage message = MulticastMessage.builder()
				.setNotification(notification)
				.putData("noticeId", String.valueOf(noticeId))
				.putData("type", "NOTICE")
				.addAllTokens(batch)
				.build();

			try {
				BatchResponse batchResponse = FirebaseMessaging.getInstance().sendEachForMulticast(message);
				log.info("FCM 배치 전송 완료 - 배치 시작 인덱스: {}, 성공: {}, 실패: {}, noticeId={}",
					i, batchResponse.getSuccessCount(), batchResponse.getFailureCount(), noticeId);

				List<SendResponse> responses = batchResponse.getResponses();
				for (int j = 0; j < responses.size(); j++) {
					SendResponse sendResponse = responses.get(j);
					if (!sendResponse.isSuccessful() && sendResponse.getException() != null) {
						String errorCode = sendResponse.getException().getMessagingErrorCode() != null
							? sendResponse.getException().getMessagingErrorCode().name()
							: "UNKNOWN";
						log.warn("FCM 전송 실패 - errorCode={}, message={}, token={}",
							errorCode, sendResponse.getException().getMessage(), maskToken(batch.get(j)));

						if ("UNREGISTERED".equals(errorCode)) {
							fcmTokenRepository.deleteByToken(batch.get(j));
							log.info("FCM 만료 토큰 삭제 - token={}", maskToken(batch.get(j)));
						}
					}
				}
			} catch (Exception e) {
				failedBatches++;
				lastFailure = e;
				log.warn("FCM 배치 전송 실패 - 배치 시작 인덱스: {}, 대상 토큰: {}개, noticeId={}, 원인: {}",
					i, batch.size(), noticeId, e.toString());
			}
		}

		if (failedBatches == 0) {
			return;
		}
		if (failedBatches == totalBatches) {
			// 전부 실패한 경우에만 호출자에게 실패를 알린다.
			throw new FcmSendException(lastFailure.getMessage());
		}
		// 일부 사용자가 알림을 받지 못한 상태이므로 ERROR로 남긴다. (배치별 원인은 위의 WARN 로그)
		log.error("FCM 알림 일부 배치 전송 실패 - 실패 {}/{} 배치, noticeId={}", failedBatches, totalBatches, noticeId);
	}

	// FCM 토큰은 기기 식별 자격 증명이므로 로그에는 앞 8자리만 남긴다.
	static String maskToken(String token) {
		if (token == null || token.length() <= 8) {
			return "****";
		}
		return token.substring(0, 8) + "****";
	}
}
