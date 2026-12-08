package library.model;

/** 팀룸. capacity 는 원본 열 AvailableSeats(정원), open 은 ReservationAvailable. */
public record TeamRoom(int teamRoomId, String name, int capacity, boolean open) {
}
