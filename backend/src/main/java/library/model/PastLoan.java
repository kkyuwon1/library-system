package library.model;

import java.time.LocalDate;

/** 반납이 끝난 대출 한 건 (loanhistory 한 줄 + 도서 제목). */
public record PastLoan(int loanId, String bookId, String title, String memberId,
                       LocalDate borrowDate, LocalDate dueDate, LocalDate returnDate,
                       int overdueDays, int renewCount) {
}
