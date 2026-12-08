package library.model;

/** 시설 관리 목록의 팀룸. remaining 은 끝나지 않은 예약 수. */
public record TeamRoomInfo(int teamRoomId, String name, int capacity, boolean open, int remaining) {
}
