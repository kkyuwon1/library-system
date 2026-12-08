package library.model;

import java.math.BigDecimal;

/** 인사 화면의 직원. 부서가 없으면 departmentId·departmentName 이 null, salary 는 연봉(원). */
public record EmployeeInfo(int employeeId, String name, Integer departmentId, String departmentName,
                           BigDecimal salary) {
}
