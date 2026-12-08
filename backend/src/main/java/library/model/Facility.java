package library.model;

/**
 * 시설 관리 목록의 한 줄 (libraryfacilities + 담당 직원 + availablerooms).
 * 열람실이 아니면 totalSeats·availableSeats 가 null. remaining 은 끝나지 않은 열람실 예약 수.
 */
public record Facility(int facilityId, String name, String location, Integer managerId, String managerName,
                       Integer totalSeats, Integer availableSeats, int remaining) {
}
