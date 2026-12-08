package library.model;

import java.time.LocalDate;

/**
 * 회원 목록 한 줄.
 *
 * @param penaltyUntil 대출 정지 중이면 다시 빌릴 수 있는 날, 아니면 null
 */
public record MemberSummary(String memberId, String memberName, String phoneNumber,
                            int borrowedCount, int overdueCount, LocalDate penaltyUntil) {
}
