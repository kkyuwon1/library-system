package library.model;

import java.time.LocalDate;

/**
 * 대출 중인 책 한 권 (borrowedbooks 한 줄 + 도서·회원 이름).
 *
 * @param daysLeft 반납 예정일까지 남은 날수 (MySQL CURDATE() 기준). 0 이면 오늘까지, 음수면 연체.
 */
public record Loan(String bookId, String title, String memberId, String memberName,
                   LocalDate borrowDate, LocalDate dueDate, int renewCount, int daysLeft) {

    public boolean overdue() {
        return daysLeft < 0;
    }
}
