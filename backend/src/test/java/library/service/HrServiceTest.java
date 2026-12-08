package library.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import library.TestDatabase;
import library.model.Department;
import library.service.HrService.DepartmentForm;
import library.service.HrService.EmployeeForm;
import library.service.HrService.EmployeeView;
import library.service.HrService.VacationForm;
import library.service.HrService.VacationView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** 오늘 = 2030-01-07. fixture: 1 열람봉사과(9001), 2 행정지원과(인사 권한, 9003), 부서 없는 9002. */
class HrServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2030, 1, 7);

    private HrService hr;

    @BeforeEach
    void setUp() {
        hr = new HrService(TestDatabase.fresh(), Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    private static void assertRule(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
    }

    private VacationView leave(int employeeId, LocalDate start, LocalDate end) {
        return hr.addVacation(new VacationForm(employeeId, start, end, "연차"));
    }

    private EmployeeView employee(int id) {
        return hr.staff().employees().stream().filter(e -> e.employeeId() == id).findFirst().orElseThrow();
    }

    @Test
    void onlyHrDepartmentHasAccess() {
        assertDoesNotThrow(() -> hr.requireAccess(9003));
        assertRule("HR_ONLY", () -> hr.requireAccess(9001));
        assertRule("HR_ONLY", () -> hr.requireAccess(9002));
        assertRule("HR_ONLY", () -> hr.requireAccess(7777));
    }

    @Test
    void createsDepartmentAndEmployee() {
        Department d = hr.createDepartment(new DepartmentForm(null, " 시설운영과 ", "지하 1층"));
        assertEquals(3, d.departmentId());
        assertEquals("시설운영과", d.name());
        assertFalse(d.hrAccess());
        assertRule("DUPLICATE_DEPARTMENT", () -> hr.createDepartment(new DepartmentForm(null, "행정지원과", null)));

        EmployeeView e = hr.createEmployee(new EmployeeForm(null, "새직원", 3, 36_000_000L));
        assertEquals(9004, e.employeeId());
        assertEquals("시설운영과", e.departmentName());
        assertEquals(36_000_000L, e.salary());
        assertEquals(0, e.leaveDaysThisYear());
        assertEquals(1, hr.staff().departments().get(2).headcount());

        Department renamed = hr.updateDepartment(new DepartmentForm(3, "시설관리과", "지하 1층"));
        assertEquals("시설관리과", renamed.name());
        assertRule("DUPLICATE_DEPARTMENT", () -> hr.updateDepartment(new DepartmentForm(3, "열람봉사과", null)));
        assertRule("DEPARTMENT_NOT_FOUND", () -> hr.updateDepartment(new DepartmentForm(99, "없음", null)));
    }

    @Test
    void employeeInputIsChecked() {
        assertRule("INVALID_INPUT", () -> hr.createEmployee(new EmployeeForm(null, " ", 1, 30_000_000L)));
        assertRule("INVALID_INPUT", () -> hr.createEmployee(new EmployeeForm(null, "이름", null, 30_000_000L)));
        assertRule("INVALID_INPUT", () -> hr.createEmployee(new EmployeeForm(null, "이름", 1, 0L)));
        assertRule("INVALID_INPUT", () -> hr.createEmployee(new EmployeeForm(null, "이름", 1, 100_000_000L)));
        assertRule("DEPARTMENT_NOT_FOUND", () -> hr.createEmployee(new EmployeeForm(null, "이름", 99, 30_000_000L)));
        assertRule("EMPLOYEE_NOT_FOUND", () -> hr.updateEmployee(new EmployeeForm(7777, "이름", 1, 30_000_000L), 9003));
    }

    @Test
    void cannotMoveOwnDepartment() {
        assertRule("SELF_DEPARTMENT", () -> hr.updateEmployee(new EmployeeForm(9003, "직원삼", 1, 36_000_000L), 9003));
        EmployeeView self = hr.updateEmployee(new EmployeeForm(9003, "직원삼", 2, 40_000_000L), 9003);
        assertEquals(40_000_000L, self.salary());

        EmployeeView moved = hr.updateEmployee(new EmployeeForm(9002, "직원이", 2, 36_000_000L), 9003);
        assertEquals("행정지원과", moved.departmentName());
        assertDoesNotThrow(() -> hr.requireAccess(9002));
    }

    @Test
    void vacationRules() {
        VacationView now = leave(9001, TODAY.minusDays(1), TODAY.plusDays(1));
        assertEquals(3, now.days());
        assertEquals("ON", now.status());
        assertEquals("사용 중", now.statusLabel());
        assertEquals("직원일", now.employeeName());

        assertRule("VACATION_OVERLAP", () -> leave(9001, TODAY.plusDays(1), TODAY.plusDays(2)));
        assertRule("INVALID_INPUT", () -> leave(9001, TODAY.plusDays(5), TODAY.plusDays(4)));
        assertRule("INVALID_INPUT", () -> leave(9001, TODAY.plusDays(10), TODAY.plusDays(40)));
        assertRule("INVALID_INPUT", () -> hr.addVacation(new VacationForm(9001, TODAY.plusDays(10), null, "연차")));
        assertRule("INVALID_INPUT", () -> hr.addVacation(new VacationForm(9001, TODAY.plusDays(10), TODAY.plusDays(10), " ")));
        assertRule("EMPLOYEE_NOT_FOUND", () -> leave(7777, TODAY.plusDays(10), TODAY.plusDays(10)));

        assertEquals("USED", leave(9001, LocalDate.of(2029, 12, 30), LocalDate.of(2030, 1, 2)).status());
        assertEquals("PLANNED", leave(9001, TODAY.plusDays(2), TODAY.plusDays(2)).status());
        assertEquals("예정", leave(9002, TODAY.plusDays(2), TODAY.plusDays(2)).statusLabel());
    }

    @Test
    void staffShowsThisYearsLeaveAndWhoIsOff() {
        leave(9001, TODAY.minusDays(1), TODAY.plusDays(1));                       // 3일, 오늘 휴가 중
        leave(9001, LocalDate.of(2029, 12, 30), LocalDate.of(2030, 1, 2));        // 올해 날짜는 1·2일만
        leave(9002, LocalDate.of(2029, 11, 1), LocalDate.of(2029, 11, 3));        // 작년

        EmployeeView e1 = employee(9001);
        assertEquals(5, e1.leaveDaysThisYear());
        assertTrue(e1.onLeave());
        EmployeeView e2 = employee(9002);
        assertEquals(0, e2.leaveDaysThisYear());
        assertFalse(e2.onLeave());
    }

    @Test
    void vacationsCanBeListedAndDeleted() {
        VacationView a = leave(9001, TODAY.plusDays(3), TODAY.plusDays(3));
        leave(9001, TODAY.plusDays(10), TODAY.plusDays(11));
        leave(9002, TODAY.plusDays(3), TODAY.plusDays(3));

        assertEquals(3, hr.vacations(null).size());
        assertEquals(TODAY.plusDays(10), hr.vacations(9001).get(0).startDate());
        assertEquals(2, hr.vacations(9001).size());

        hr.deleteVacation(a.vacationId());
        assertEquals(1, hr.vacations(9001).size());
        assertRule("VACATION_NOT_FOUND", () -> hr.deleteVacation(a.vacationId()));
    }
}
