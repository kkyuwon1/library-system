package library.model;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 행사 (events + eventtypes). deadline 은 원본 열 RegistrationPeriod(접수 마감일), capacity 는 NumberOfPeople(정원).
 * 접수 마감일·정원이 비면 각각 행사 날짜까지 접수, 제한 없음. applied 는 신청 수.
 */
public record Event(int eventId, String name, Integer typeId, String typeName, String condition, LocalDate date,
                    LocalTime startTime, String location, LocalDate deadline, Integer capacity, int applied) {
}
