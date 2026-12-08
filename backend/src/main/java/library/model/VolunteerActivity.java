package library.model;

import java.time.LocalDate;
import java.time.LocalTime;

/** 자원봉사 활동 한 건. hours: 그날 인정 시간(길이). */
public record VolunteerActivity(int activityId, int workerId, LocalDate date, LocalTime hours, String description) {
}
