package library.model;

/** 미디어 감상 좌석. 같은 유형(type)의 자료만 이 좌석에서 본다. remaining 은 끝나지 않은 예약 수. */
public record MediaSeat(int seatNumber, String location, String type, int remaining) {
}
