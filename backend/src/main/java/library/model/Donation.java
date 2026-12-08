package library.model;

import java.time.LocalDate;

/** 기증 기록 (donatedbooks 한 줄 + 기증자 이름). */
public record Donation(String bookId, String donorId, String donorName, LocalDate donationDate) {
}
