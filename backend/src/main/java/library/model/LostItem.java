package library.model;

import java.time.LocalDate;

/** 습득물. status 는 KEPT(보관 중)·RETURNED(반환)·DISPOSED(처분), processedDate 는 반환·처분한 날. */
public record LostItem(int lostItemId, String type, String foundLocation, LocalDate foundDate, String status,
                       LocalDate processedDate, String note) {
}
