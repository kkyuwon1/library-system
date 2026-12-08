package library.model;

import java.time.LocalDate;

/** 시설 관리 목록의 미디어 자료. seats 는 같은 유형의 감상 좌석 수, remaining 은 끝나지 않은 예약 수. */
public record MediaInfo(int mediaId, String type, String title, String author, String location,
                        LocalDate registrationDate, int seats, int remaining) {
}
