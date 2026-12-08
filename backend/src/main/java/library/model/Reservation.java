package library.model;

import java.time.LocalDateTime;

/**
 * 종류에 상관없이 화면에 보여 줄 예약 한 건.
 *
 * @param place  열람실이면 "제1열람실 7번", 팀룸이면 방 이름, 미디어면 "DVD 「인터스텔라」"
 * @param detail 팀룸이면 "4명", 미디어면 "좌석 1번", 열람실이면 null
 */
public record Reservation(ReservationKind kind, int id, String memberId, String memberName, String place,
                          String detail, LocalDateTime start, LocalDateTime end) {
}
