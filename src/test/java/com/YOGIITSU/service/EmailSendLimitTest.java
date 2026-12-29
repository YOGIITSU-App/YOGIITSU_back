package com.YOGIITSU.service;

import com.YOGIITSU.exception.auth.TooManyRequestsException;
import com.YOGIITSU.security.AttemptLimiter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
class EmailSendLimitTest {

	@Spy
	private AttemptLimiter attemptLimiter = new AttemptLimiter();

	@InjectMocks
	private EmailService emailService;

	@Test
	@DisplayName("같은_이메일_재전송_간격내_재요청_거부")
	void sameEmailWithinCooldown() {
		assertDoesNotThrow(() -> emailService.checkSendLimit("a@gmail.com"));
		assertThrows(TooManyRequestsException.class, () -> emailService.checkSendLimit("A@gmail.com "));
	}

	@Test
	@DisplayName("서로_다른_이메일이어도_전체_분당_한도_초과시_거부")
	void globalLimitAcrossDifferentEmails() {
		for (int i = 0; i < 10; i++) {
			String email = "user" + i + "@gmail.com";
			assertDoesNotThrow(() -> emailService.checkSendLimit(email));
		}
		assertThrows(TooManyRequestsException.class, () -> emailService.checkSendLimit("other@gmail.com"));
	}
}
