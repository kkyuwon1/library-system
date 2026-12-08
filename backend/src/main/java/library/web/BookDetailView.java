package library.web;

import java.time.LocalDate;
import library.model.BookDetail;
import library.model.Donation;
import library.model.Loan;

/** 직원 화면의 도서 상세 JSON. */
record BookDetailView(BookView book, String classification, String statusReason, LocalDate lostDate,
                      Donation donation, RecommendationView recommendation, Loan loan,
                      int sameTitleTotal, int sameTitleAvailable, int loanCount) {

    static BookDetailView of(BookDetail d) {
        return new BookDetailView(BookView.of(d.book()), d.classification(), d.statusReason(), d.lostDate(),
                d.donation(), d.recommendation() == null ? null : RecommendationView.of(d.recommendation()),
                d.loan(), d.sameTitleTotal(), d.sameTitleAvailable(), d.loanCount());
    }
}
