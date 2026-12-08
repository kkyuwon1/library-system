package library.model;

/** 직원. departmentId·departmentName 은 부서가 없으면 null. */
public record Employee(int employeeId, String employeeName, Integer departmentId, String departmentName) {
}
