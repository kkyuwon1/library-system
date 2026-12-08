package library.model;

import java.time.LocalDate;

/** 미디어 자료. type 은 DVD·블루레이·오디오북 등이고 같은 유형의 감상 좌석에서 본다. */
public record Media(int mediaId, String type, String title, String author, String location,
                    LocalDate registrationDate) {
}
