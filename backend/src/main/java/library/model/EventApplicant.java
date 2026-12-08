package library.model;

import java.time.LocalDateTime;

/** 행사 신청자 (직원 화면). phone 은 연락용 회원 전화번호. */
public record EventApplicant(String memberId, String memberName, String phone, LocalDateTime appliedAt) {
}
