package library.model;

import java.time.LocalDateTime;

/** 예약된 시간대. ownerId 는 팀룸이면 팀룸ID, 미디어면 자료ID (누가 예약했는지는 담지 않는다). */
public record TimeSlot(int ownerId, LocalDateTime start, LocalDateTime end) {
}
