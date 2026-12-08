package library.web;

import java.time.LocalDate;
import library.model.Recommendation;

/** 추천 도서 JSON. 도서 상태는 코드와 한국어 표시를 함께 보낸다. */
record RecommendationView(String bookId, String title, String author, String publisher, String genreName,
                          String status, String statusLabel, int employeeId, String employeeName, String comment,
                          LocalDate recommendDate) {

    static RecommendationView of(Recommendation r) {
        return new RecommendationView(r.bookId(), r.title(), r.author(), r.publisher(), r.genreName(),
                r.status().name(), r.status().label(), r.employeeId(), r.employeeName(), r.comment(),
                r.recommendDate());
    }
}
