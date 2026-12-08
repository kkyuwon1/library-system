package library.model;

/** 열람실 (libraryfacilities + availablerooms). 좌석은 1번부터 totalSeats 번까지. */
public record ReadingRoom(int facilityId, String name, String location, int totalSeats, int availableSeats) {
}
