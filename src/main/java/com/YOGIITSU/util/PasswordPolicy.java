package com.YOGIITSU.util;

import com.YOGIITSU.exception.validation.InvalidPasswordFormatException;
import java.util.regex.Pattern;

/**
 * 비밀번호 형식 정책 (회원가입, 비밀번호 변경, 비밀번호 재설정 공통)
 * 앱의 입력 검증과 같은 범위를 허용한다: 8~16자, 영문/숫자/특수문자 각 1자 이상.
 */
public final class PasswordPolicy {

	// 앱이 허용하는 특수문자 + 기존 서버 허용 문자(_)
	public static final String ALLOWED_SPECIALS = "!@#$%^&*(),.?\":{}|<>_";

	private static final Pattern LETTER = Pattern.compile("[a-zA-Z]");
	private static final Pattern DIGIT = Pattern.compile("[0-9]");
	private static final Pattern SPECIAL = Pattern.compile("[" + Pattern.quote(ALLOWED_SPECIALS) + "]");
	private static final Pattern ALLOWED_ONLY =
		Pattern.compile("^[a-zA-Z0-9" + Pattern.quote(ALLOWED_SPECIALS) + "]+$");

	private PasswordPolicy() {
	}

	public static void validate(String password) {
		if (password == null || password.isBlank()) {
			throw new InvalidPasswordFormatException("비밀번호가 비어 있거나 null입니다.");
		}
		if (password.length() < 8 || password.length() > 16) {
			throw new InvalidPasswordFormatException("비밀번호는 8자 이상 16자 이하이어야 합니다.");
		}
		if (!LETTER.matcher(password).find()) {
			throw new InvalidPasswordFormatException("비밀번호에는 영문자가 최소 1자 이상 포함되어야 합니다.");
		}
		if (!DIGIT.matcher(password).find()) {
			throw new InvalidPasswordFormatException("비밀번호에는 숫자가 최소 1자 이상 포함되어야 합니다.");
		}
		if (!ALLOWED_ONLY.matcher(password).matches()) {
			throw new InvalidPasswordFormatException("비밀번호에 사용할 수 없는 문자가 포함되어 있습니다.");
		}
		if (!SPECIAL.matcher(password).find()) {
			throw new InvalidPasswordFormatException("비밀번호에는 특수문자가 최소 1자 이상 포함되어야 합니다.");
		}
	}
}
