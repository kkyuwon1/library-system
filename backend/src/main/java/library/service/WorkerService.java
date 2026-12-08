package library.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import library.dao.EmployeeDao;
import library.dao.WorkerDao;
import library.db.Database;
import library.model.Employee;
import library.model.PublicServiceWorker;
import library.model.Volunteer;
import library.model.VolunteerActivity;
import library.service.ServiceException.Kind;

/**
 * 사회복무요원·자원봉사자 관리(인사 권한 부서 전용). 둘 다 담당 직원을 한 명 둔다.
 * 부서는 따로 적지 않고 담당 직원의 부서로 보여 준다.
 */
public final class WorkerService {
    public static final double MIN_WORK_HOURS = 1;
    public static final double MAX_WORK_HOURS = 8;
    public static final double MIN_ACTIVITY_HOURS = 0.5;
    public static final double MAX_ACTIVITY_HOURS = 8;

    public enum ServiceStatus {
        SCHEDULED("복무 예정"), SERVING("복무 중"), DISCHARGED("소집 해제");

        private final String label;

        ServiceStatus(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** hours: 하루 근무 시간. */
    public record WorkerView(int workerId, String name, String phone, double hours, LocalDate startDate,
                             LocalDate endDate, int employeeId, String employeeName, String departmentName,
                             String status, String statusLabel) {
    }

    /** totalHours: 인정 시간 합. */
    public record VolunteerView(int workerId, String name, String phone, int managerId, String managerName,
                                String departmentName, int activityCount, double totalHours,
                                LocalDate lastActivityDate) {
    }

    public record ActivityView(int activityId, int workerId, LocalDate date, double hours, String description) {
    }

    /** 담당 직원 후보와 두 목록. */
    public record Overview(List<Employee> employees, List<WorkerView> workers, List<VolunteerView> volunteers) {
    }

    public record WorkerForm(Integer workerId, String name, String phone, Double hours, LocalDate startDate,
                             LocalDate endDate, Integer employeeId) {
    }

    public record VolunteerForm(Integer workerId, String name, String phone, Integer managerId) {
    }

    public record ActivityForm(Integer workerId, LocalDate date, Double hours, String description) {
    }

    private final WorkerDao dao;
    private final EmployeeDao employees;
    private final Clock clock;

    public WorkerService(Database db, Clock clock) {
        this.dao = new WorkerDao(db);
        this.employees = new EmployeeDao(db);
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    public Overview overview() {
        LocalDate today = today();
        return new Overview(employees.list(), dao.workers().stream().map(w -> view(w, today)).toList(),
                dao.volunteers().stream().map(WorkerService::view).toList());
    }

    // 사회복무요원

    public WorkerView createWorker(WorkerForm f) {
        PublicServiceWorker w = worker(0, f);
        int id = dao.transaction(c -> {
            requireEmployee(c, w.employeeId());
            return dao.insertWorker(c, w);
        });
        return worker(id);
    }

    public WorkerView updateWorker(WorkerForm f) {
        int id = Input.id(f.workerId(), "사회복무요원");
        PublicServiceWorker w = worker(id, f);
        dao.transaction(c -> {
            if (!dao.lockWorker(c, id)) {
                throw workerNotFound();
            }
            requireEmployee(c, w.employeeId());
            dao.updateWorker(c, w);
            return null;
        });
        return worker(id);
    }

    // 자원봉사자

    public VolunteerView createVolunteer(VolunteerForm f) {
        String name = Input.required(f.name(), "이름");
        String phone = Input.phone(f.phone());
        int managerId = Input.id(f.managerId(), "담당 직원");
        int id = dao.transaction(c -> {
            requireEmployee(c, managerId);
            return dao.insertVolunteer(c, name, phone, managerId);
        });
        return volunteer(id);
    }

    public VolunteerView updateVolunteer(VolunteerForm f) {
        int id = Input.id(f.workerId(), "자원봉사자");
        String name = Input.required(f.name(), "이름");
        String phone = Input.phone(f.phone());
        int managerId = Input.id(f.managerId(), "담당 직원");
        dao.transaction(c -> {
            if (!dao.lockVolunteer(c, id)) {
                throw volunteerNotFound();
            }
            requireEmployee(c, managerId);
            dao.updateVolunteer(c, id, name, phone, managerId);
            return null;
        });
        return volunteer(id);
    }

    // 활동 기록

    public List<ActivityView> activities(Integer rawId) {
        int id = Input.id(rawId, "자원봉사자");
        dao.volunteer(id).orElseThrow(WorkerService::volunteerNotFound);
        return dao.activities(id).stream().map(WorkerService::view).toList();
    }

    /** 오늘이나 그 전 날짜, 한 사람 하루 한 건. */
    public ActivityView addActivity(ActivityForm f) {
        int volunteerId = Input.id(f.workerId(), "자원봉사자");
        if (f.date() == null) {
            throw ServiceException.invalid("활동일을 입력해 주세요.");
        }
        LocalDate date = f.date();
        if (date.isAfter(today())) {
            throw ServiceException.invalid("활동일은 오늘이나 그 전이어야 합니다.");
        }
        LocalTime hours = Input.hours(f.hours(), "인정 시간", MIN_ACTIVITY_HOURS, MAX_ACTIVITY_HOURS);
        String description = Input.optional(f.description(), "활동 내용");
        int id = dao.transaction(c -> {
            if (!dao.lockVolunteer(c, volunteerId)) {
                throw volunteerNotFound();
            }
            if (dao.hasActivity(c, volunteerId, date)) {
                throw new ServiceException(Kind.RULE_VIOLATION, "ACTIVITY_EXISTS", date + " 활동 기록이 이미 있습니다.");
            }
            return dao.insertActivity(c, volunteerId, date, hours, description);
        });
        return dao.activity(id).map(WorkerService::view).orElseThrow(WorkerService::activityNotFound);
    }

    public void deleteActivity(Integer rawId) {
        int id = Input.id(rawId, "활동 기록");
        if (dao.transaction(c -> dao.deleteActivity(c, id)) == 0) {
            throw activityNotFound();
        }
    }

    private PublicServiceWorker worker(int id, WorkerForm f) {
        String name = Input.required(f.name(), "이름");
        String phone = Input.phone(f.phone());
        LocalTime hours = Input.hours(f.hours(), "하루 근무 시간", MIN_WORK_HOURS, MAX_WORK_HOURS);
        if (f.startDate() == null || f.endDate() == null) {
            throw ServiceException.invalid("복무 기간(소집일·소집 해제일)을 입력해 주세요.");
        }
        if (f.endDate().isBefore(f.startDate())) {
            throw ServiceException.invalid("소집 해제일은 소집일 뒤여야 합니다.");
        }
        int employeeId = Input.id(f.employeeId(), "담당 직원");
        return new PublicServiceWorker(id, name, phone, hours, f.startDate(), f.endDate(), employeeId, null, null);
    }

    private void requireEmployee(java.sql.Connection c, int employeeId) throws java.sql.SQLException {
        if (!dao.employeeExists(c, employeeId)) {
            throw new ServiceException(Kind.NOT_FOUND, "MANAGER_NOT_FOUND", "없는 직원입니다: " + employeeId);
        }
    }

    private WorkerView worker(int id) {
        return dao.worker(id).map(w -> view(w, today())).orElseThrow(WorkerService::workerNotFound);
    }

    private VolunteerView volunteer(int id) {
        return dao.volunteer(id).map(WorkerService::view).orElseThrow(WorkerService::volunteerNotFound);
    }

    private static WorkerView view(PublicServiceWorker w, LocalDate today) {
        ServiceStatus s = w.startDate() != null && w.startDate().isAfter(today) ? ServiceStatus.SCHEDULED
                : w.endDate() != null && w.endDate().isBefore(today) ? ServiceStatus.DISCHARGED : ServiceStatus.SERVING;
        return new WorkerView(w.workerId(), w.name(), w.phone(), Input.hoursOf(w.workingHours()), w.startDate(),
                w.endDate(), w.employeeId(), w.employeeName(), w.departmentName(), s.name(), s.label());
    }

    private static VolunteerView view(Volunteer v) {
        return new VolunteerView(v.workerId(), v.name(), v.phone(), v.managerId(), v.managerName(), v.departmentName(),
                v.activityCount(), v.totalMinutes() / 60.0, v.lastActivityDate());
    }

    private static ActivityView view(VolunteerActivity a) {
        return new ActivityView(a.activityId(), a.workerId(), a.date(), Input.hoursOf(a.hours()), a.description());
    }

    private static ServiceException workerNotFound() {
        return new ServiceException(Kind.NOT_FOUND, "WORKER_NOT_FOUND", "없는 사회복무요원입니다.");
    }

    private static ServiceException volunteerNotFound() {
        return new ServiceException(Kind.NOT_FOUND, "VOLUNTEER_NOT_FOUND", "없는 자원봉사자입니다.");
    }

    private static ServiceException activityNotFound() {
        return new ServiceException(Kind.NOT_FOUND, "ACTIVITY_NOT_FOUND", "없는 활동 기록입니다.");
    }
}
