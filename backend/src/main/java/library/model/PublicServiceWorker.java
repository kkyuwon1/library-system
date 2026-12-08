package library.model;

import java.time.LocalDate;
import java.time.LocalTime;

/** 사회복무요원. workingHours: 하루 근무 시간(길이), 복무 기간 startDate(소집일) ~ endDate(소집 해제일). */
public record PublicServiceWorker(int workerId, String name, String phone, LocalTime workingHours,
                                  LocalDate startDate, LocalDate endDate, int employeeId, String employeeName,
                                  String departmentName) {
}
