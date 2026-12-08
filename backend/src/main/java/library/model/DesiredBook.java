package library.model;

import java.time.LocalDate;

/**
 * 희망 도서 신청 (desiredbooks 한 줄 + 신청 회원 이름).
 *
 * @param status REQUESTED(대기) · ACQUIRED(구비) · REJECTED(반려)
 * @param bookId 구비됐으면 그 도서ID
 */
public record DesiredBook(int requestId, String memberId, String memberName, String title, String author,
                          String publisher, LocalDate requestDate, String status, String bookId,
                          LocalDate processedDate, String rejectReason) {
}
