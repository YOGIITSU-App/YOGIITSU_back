package com.YOGIITSU.exception.user;

import com.YOGIITSU.exception.ErrorCode;

/**
 * 작성한 공지사항이 있는 회원(관리자)의 탈퇴 시도 예외
 */
public class MemberHasNoticesException extends UserException {

    private static final long serialVersionUID = 1L;

    public MemberHasNoticesException() {
        super(ErrorCode.MEMBER_HAS_NOTICES);
    }
}
