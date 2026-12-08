package library.model;

import java.time.LocalDate;

/** 휴가 사용 한 건(employeevacationusage). days = 기간의 달력 날수. */
public record Vacation(int vacationId, int employeeId, String employeeName, LocalDate startDate, LocalDate endDate,
                       int days, String reason) {
}
