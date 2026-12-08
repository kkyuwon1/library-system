package library.model;

import java.time.LocalDate;

/** 사서 추천 도서 (recommendedbooks 한 줄 + 도서·직원 정보). */
public record Recommendation(String bookId, String title, String author, String publisher, String genreName,
                             BookStatus status, int employeeId, String employeeName, String comment,
                             LocalDate recommendDate) {
}
