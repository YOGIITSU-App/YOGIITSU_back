package com.YOGIITSU.repository;

import com.YOGIITSU.entity.Member;
import com.YOGIITSU.entity.Notice;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

    List<Notice> findAllByOrderByNoticeAtDesc();

    // 최근 공지사항 5건 (챗봇 안내용)
    List<Notice> findTop5ByOrderByNoticeAtDesc();

    // 해당 회원이 작성한 공지사항 존재 여부 (회원 탈퇴 가능 여부 확인)
    boolean existsByMember(Member member);
}