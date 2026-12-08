package library.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import library.dao.EmployeeDao;
import library.dao.HrDao;
import library.db.Database;
import library.model.Department;
import library.model.EmployeeInfo;
import library.model.Vacation;
import library.service.ServiceException.Kind;

/**
 * 인사 관리: 부서·직원(연봉) 등록·수정, 휴가 사용 내역 등록·삭제.
 * 인사 권한(departments.HRAccess) 부서의 직원만 쓴다. API 가 요청마다 {@link #requireAccess} 로 확인한다.
 */
public final class HrService {
    /** 휴가 한 건의 최대 날수. */
    public static final int MAX_VACATION_DAYS = 30;
    /** 연봉 상한(원). Salary decimal(10,2) 의 정수부. */
    public static final long MAX_SALARY = 99_999_999L;

    public enum VacationStatus {
        PLANNED("예정"), ON("사용 중"), USED("사용 완료");

        private final String label;

        VacationStatus(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** 직원 목록의 한 줄. salary: 연봉(원), leaveDaysThisYear: 올해 날짜에 걸친 휴가 일수, onLeave: 오늘 휴가 중. */
    public record EmployeeView(int employeeId, String name, Integer departmentId, String departmentName, Long salary,
                               int leaveDaysThisYear, boolean onLeave) {
    }

    public record Staff(List<Department> departments, List<EmployeeView> employees) {
    }

    public record VacationView(int vacationId, int employeeId, String employeeName, LocalDate startDate,
                               LocalDate endDate, int days, String reason, String status, String statusLabel) {
    }

    public record DepartmentForm(Integer departmentId, String name, String location) {
    }

    public record EmployeeForm(Integer employeeId, String name, Integer departmentId, Long salary) {
    }

    public record VacationForm(Integer employeeId, LocalDate startDate, LocalDate endDate, String reason) {
    }

    private final HrDao dao;
    private final EmployeeDao employees;
    private final Clock clock;

    public HrService(Database db, Clock clock) {
        this.dao = new HrDao(db);
        this.employees = new EmployeeDao(db);
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** 인사 권한 부서의 직원이 아니면 403(HR_ONLY). */
    public void requireAccess(int employeeId) {
        if (!employees.hasHrAccess(employeeId)) {
            throw new ServiceException(Kind.FORBIDDEN, "HR_ONLY", "인사 권한 부서 전용입니다.");
        }
    }

    public Staff staff() {
        LocalDate today = today();
        List<Vacation> all = dao.vacations(null);
        Map<Integer, Integer> days = new HashMap<>();
        Set<Integer> onLeave = new HashSet<>();
        LocalDate yearStart = today.withDayOfYear(1);
        LocalDate yearEnd = today.withDayOfYear(today.lengthOfYear());
        for (Vacation v : all) {
            days.merge(v.employeeId(), daysWithin(v, yearStart, yearEnd), Integer::sum);
            if (!v.startDate().isAfter(today) && !v.endDate().isBefore(today)) {
                onLeave.add(v.employeeId());
            }
        }
        List<EmployeeView> list = dao.employees().stream().map(e -> view(e, days.getOrDefault(e.employeeId(), 0),
                onLeave.contains(e.employeeId()))).toList();
        return new Staff(dao.departments(), list);
    }

    // 부서

    public Department createDepartment(DepartmentForm f) {
        String name = Input.required(f.name(), "부서명");
        String location = Input.optional(f.location(), "위치");
        int id = dao.transaction(c -> {
            if (dao.departmentNameTaken(c, name, 0)) {
                throw duplicateDepartment(name);
            }
            return dao.insertDepartment(c, name, location);
        });
        return department(id);
    }

    public Department updateDepartment(DepartmentForm f) {
        int id = Input.id(f.departmentId(), "부서");
        String name = Input.required(f.name(), "부서명");
        String location = Input.optional(f.location(), "위치");
        dao.transaction(c -> {
            if (!dao.lockDepartment(c, id)) {
                throw departmentNotFound();
            }
            if (dao.departmentNameTaken(c, name, id)) {
                throw duplicateDepartment(name);
            }
            dao.updateDepartment(c, id, name, location);
            return null;
        });
        return department(id);
    }

    // 직원

    public EmployeeView createEmployee(EmployeeForm f) {
        String name = Input.required(f.name(), "이름");
        int departmentId = departmentId(f.departmentId());
        BigDecimal salary = salary(f.salary());
        int id = dao.transaction(c -> {
            if (!dao.lockDepartment(c, departmentId)) {
                throw departmentNotFound();
            }
            return dao.insertEmployee(c, name, departmentId, salary);
        });
        return employee(id);
    }

    /** @param actorId 수정하는 직원. 본인의 부서는 바꿀 수 없다(스스로 인사 권한을 잃지 않게). */
    public EmployeeView updateEmployee(EmployeeForm f, int actorId) {
        int id = Input.id(f.employeeId(), "직원");
        String name = Input.required(f.name(), "이름");
        int departmentId = departmentId(f.departmentId());
        BigDecimal salary = salary(f.salary());
        dao.transaction(c -> {
            EmployeeInfo old = dao.lockEmployee(c, id).orElseThrow(HrService::employeeNotFound);
            if (id == actorId && !Integer.valueOf(departmentId).equals(old.departmentId())) {
                throw new ServiceException(Kind.RULE_VIOLATION, "SELF_DEPARTMENT", "본인 부서는 바꿀 수 없습니다.");
            }
            if (!dao.lockDepartment(c, departmentId)) {
                throw departmentNotFound();
            }
            dao.updateEmployee(c, id, name, departmentId, salary);
            return null;
        });
        return employee(id);
    }

    // 휴가

    /** @param employeeId null 이면 모든 직원 */
    public List<VacationView> vacations(Integer employeeId) {
        LocalDate today = today();
        return dao.vacations(employeeId).stream().map(v -> view(v, today)).toList();
    }

    /** 지난 기간도 기록할 수 있다(사용 내역). 같은 직원의 기간이 겹치면 거부. */
    public VacationView addVacation(VacationForm f) {
        int employeeId = Input.id(f.employeeId(), "직원");
        if (f.startDate() == null || f.endDate() == null) {
            throw ServiceException.invalid("휴가 기간을 입력해 주세요.");
        }
        LocalDate start = f.startDate();
        LocalDate end = f.endDate();
        if (end.isBefore(start)) {
            throw ServiceException.invalid("종료일은 시작일과 같거나 그 뒤여야 합니다.");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_VACATION_DAYS) {
            throw ServiceException.invalid("휴가는 한 번에 " + MAX_VACATION_DAYS + "일까지 등록할 수 있습니다.");
        }
        String reason = Input.required(f.reason(), "사유");
        int id = dao.transaction(c -> {
            dao.lockEmployee(c, employeeId).orElseThrow(HrService::employeeNotFound);
            dao.overlapping(c, employeeId, start, end).ifPresent(v -> {
                throw new ServiceException(Kind.RULE_VIOLATION, "VACATION_OVERLAP",
                        "기간이 겹치는 휴가가 있습니다: " + v.startDate() + " ~ " + v.endDate() + " " + v.reason());
            });
            return dao.insertVacation(c, employeeId, start, end, (int) days, reason);
        });
        return dao.vacation(id).map(v -> view(v, today())).orElseThrow(HrService::vacationNotFound);
    }

    /** 잘못 넣은 기록을 지운다. */
    public void deleteVacation(Integer rawId) {
        int id = Input.id(rawId, "휴가");
        int removed = dao.transaction(c -> dao.deleteVacation(c, id));
        if (removed == 0) {
            throw vacationNotFound();
        }
    }

    private Department department(int id) {
        return dao.department(id).orElseThrow(HrService::departmentNotFound);
    }

    /** 방금 바꾼 직원 한 명을 목록과 같은 모양으로. */
    private EmployeeView employee(int id) {
        return staff().employees().stream().filter(e -> e.employeeId() == id).findFirst()
                .orElseThrow(HrService::employeeNotFound);
    }

    private static EmployeeView view(EmployeeInfo e, int leaveDays, boolean onLeave) {
        return new EmployeeView(e.employeeId(), e.name(), e.departmentId(), e.departmentName(),
                e.salary() == null ? null : e.salary().longValue(), leaveDays, onLeave);
    }

    private static VacationView view(Vacation v, LocalDate today) {
        VacationStatus s = v.startDate().isAfter(today) ? VacationStatus.PLANNED
                : v.endDate().isBefore(today) ? VacationStatus.USED : VacationStatus.ON;
        return new VacationView(v.vacationId(), v.employeeId(), v.employeeName(), v.startDate(), v.endDate(), v.days(),
                v.reason(), s.name(), s.label());
    }

    /** 휴가 기간 중 [from, to] 안에 드는 날수. */
    private static int daysWithin(Vacation v, LocalDate from, LocalDate to) {
        LocalDate start = v.startDate().isBefore(from) ? from : v.startDate();
        LocalDate end = v.endDate().isAfter(to) ? to : v.endDate();
        return end.isBefore(start) ? 0 : (int) ChronoUnit.DAYS.between(start, end) + 1;
    }

    private static int departmentId(Integer id) {
        if (id == null) {
            throw ServiceException.invalid("부서를 골라 주세요.");
        }
        return id;
    }

    private static BigDecimal salary(Long value) {
        if (value == null) {
            throw ServiceException.invalid("연봉을 입력해 주세요.");
        }
        if (value < 1 || value > MAX_SALARY) {
            throw ServiceException.invalid("연봉: 1 ~ 99,999,999원");
        }
        return BigDecimal.valueOf(value);
    }

    private static ServiceException duplicateDepartment(String name) {
        return new ServiceException(Kind.RULE_VIOLATION, "DUPLICATE_DEPARTMENT", "이미 있는 부서명입니다: " + name);
    }

    static ServiceException employeeNotFound() {
        return new ServiceException(Kind.NOT_FOUND, "EMPLOYEE_NOT_FOUND", "없는 직원입니다.");
    }

    private static ServiceException departmentNotFound() {
        return new ServiceException(Kind.NOT_FOUND, "DEPARTMENT_NOT_FOUND", "없는 부서입니다.");
    }

    private static ServiceException vacationNotFound() {
        return new ServiceException(Kind.NOT_FOUND, "VACATION_NOT_FOUND", "없는 휴가 기록입니다.");
    }
}
