package library.model;

import java.time.LocalDate;

/**
 * 직원 화면의 도서 상세.
 *
 * @param statusReason   대출 불가 사유 (대출 불가일 때)
 * @param lostDate       분실일 (분실일 때)
 * @param loan           대출 중이면 그 대출, 아니면 null
 * @param sameTitleTotal 같은 서명(띄어쓰기 무시) 소장 권수
 * @param sameTitleAvailable 그중 대출 가능 권수 (CheckBookStock)
 * @param loanCount      지금까지 대출 횟수 (반납된 대출 + 대출 중)
 */
public record BookDetail(Book book, String classification, String statusReason, LocalDate lostDate,
                         Donation donation, Recommendation recommendation, Loan loan,
                         int sameTitleTotal, int sameTitleAvailable, int loanCount) {
}
