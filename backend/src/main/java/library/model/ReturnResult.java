package library.model;

import java.time.LocalDate;

/**
 * 반납 처리 결과.
 *
 * @param penaltyUntil 늦게 반납해 대출이 정지됐으면 다시 빌릴 수 있는 날. 정지가 없으면 null.
 */
public record ReturnResult(String bookId, String title, String memberId, String memberName,
                           int overdueDays, LocalDate penaltyUntil) {
}
