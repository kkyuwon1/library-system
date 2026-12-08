package library.model;

import java.time.LocalDate;

/** 자원봉사자와 활동 합계. totalMinutes: 인정 시간 합(분), lastActivityDate: 활동이 없으면 null. */
public record Volunteer(int workerId, String name, String phone, int managerId, String managerName,
                        String departmentName, int activityCount, int totalMinutes, LocalDate lastActivityDate) {
}
