package library.model;

import java.time.LocalDate;
import java.util.List;

/**
 * 회원 한 명의 대출 현황. 이용자 '내 서재'와 직원 회원 상세가 함께 쓴다.
 *
 * @param penaltyUntil 대출 정지 중이면 다시 빌릴 수 있는 날, 아니면 null
 */
public record MemberDetail(Member member, BorrowCheck borrowCheck, LocalDate penaltyUntil,
                           List<Loan> loans, List<PastLoan> history) {
}
