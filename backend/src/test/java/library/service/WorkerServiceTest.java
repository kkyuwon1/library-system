package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import library.TestDatabase;
import library.service.WorkerService.ActivityForm;
import library.service.WorkerService.ActivityView;
import library.service.WorkerService.VolunteerForm;
import library.service.WorkerService.VolunteerView;
import library.service.WorkerService.WorkerForm;
import library.service.WorkerService.WorkerView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** 오늘 = 2030-01-07. fixture 에는 요원·봉사자가 없다. 9001 열람봉사과, 9003 행정지원과. */
class WorkerServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2030, 1, 7);

    private WorkerService workers;

    @BeforeEach
    void setUp() {
        workers = new WorkerService(TestDatabase.fresh(),
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    private static void assertRule(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
    }

    private static WorkerForm worker(Double hours, LocalDate start, LocalDate end, Integer employeeId) {
        return new WorkerForm(null, "요원", "010-1111-2222", hours, start, end, employeeId);
    }

    private VolunteerView volunteer(int id) {
        return workers.overview().volunteers().stream().filter(v -> v.workerId() == id).findFirst().orElseThrow();
    }

    @Test
    void workerStatusFollowsServicePeriod() {
        WorkerView serving = workers.createWorker(worker(8.0, TODAY.minusDays(100), TODAY.plusDays(500), 9001));
        assertEquals(1, serving.workerId());
        assertEquals(8.0, serving.hours());
        assertEquals("SERVING", serving.status());
        assertEquals("복무 중", serving.statusLabel());
        assertEquals("직원일", serving.employeeName());
        assertEquals("열람봉사과", serving.departmentName());

        assertEquals("DISCHARGED", workers.createWorker(worker(8.0, TODAY.minusDays(700), TODAY.minusDays(1), 9001)).status());
        assertEquals("SCHEDULED", workers.createWorker(worker(4.5, TODAY.plusDays(3), TODAY.plusDays(600), 9003)).status());
        assertEquals(3, workers.overview().workers().size());

        WorkerView moved = workers.updateWorker(new WorkerForm(1, "요원", null, 6.0, TODAY.minusDays(100),
                TODAY.plusDays(500), 9003));
        assertEquals("행정지원과", moved.departmentName());
        assertEquals(6.0, moved.hours());
        assertNull(moved.phone());
    }

    @Test
    void workerInputIsChecked() {
        LocalDate s = TODAY;
        LocalDate e = TODAY.plusDays(500);
        assertRule("INVALID_INPUT", () -> workers.createWorker(worker(0.5, s, e, 9001)));
        assertRule("INVALID_INPUT", () -> workers.createWorker(worker(8.5, s, e, 9001)));
        assertRule("INVALID_INPUT", () -> workers.createWorker(worker(1.25, s, e, 9001)));
        assertRule("INVALID_INPUT", () -> workers.createWorker(worker(null, s, e, 9001)));
        assertRule("INVALID_INPUT", () -> workers.createWorker(worker(8.0, e, s, 9001)));
        assertRule("INVALID_INPUT", () -> workers.createWorker(worker(8.0, s, null, 9001)));
        assertRule("INVALID_INPUT", () -> workers.createWorker(new WorkerForm(null, "요원", "abc", 8.0, s, e, 9001)));
        assertRule("MANAGER_NOT_FOUND", () -> workers.createWorker(worker(8.0, s, e, 7777)));
        assertRule("WORKER_NOT_FOUND", () -> workers.updateWorker(new WorkerForm(99, "요원", null, 8.0, s, e, 9001)));
    }

    @Test
    void volunteerActivitiesAddUp() {
        VolunteerView v = workers.createVolunteer(new VolunteerForm(null, " 봉사자 ", "010-2222-3333", 9003));
        assertEquals(1, v.workerId());
        assertEquals("봉사자", v.name());
        assertEquals("행정지원과", v.departmentName());
        assertEquals(0, v.activityCount());
        assertNull(v.lastActivityDate());

        ActivityView a = workers.addActivity(new ActivityForm(1, TODAY, 2.5, "서가 정리"));
        assertEquals(2.5, a.hours());
        workers.addActivity(new ActivityForm(1, TODAY.minusDays(7), 3.0, null));

        VolunteerView after = volunteer(1);
        assertEquals(2, after.activityCount());
        assertEquals(5.5, after.totalHours());
        assertEquals(TODAY, after.lastActivityDate());

        List<ActivityView> list = workers.activities(1);
        assertEquals(TODAY, list.get(0).date());
        assertEquals(TODAY.minusDays(7), list.get(1).date());

        workers.deleteActivity(a.activityId());
        assertEquals(3.0, volunteer(1).totalHours());
        assertRule("ACTIVITY_NOT_FOUND", () -> workers.deleteActivity(a.activityId()));
    }

    @Test
    void activityInputIsChecked() {
        workers.createVolunteer(new VolunteerForm(null, "봉사자", null, 9001));
        workers.addActivity(new ActivityForm(1, TODAY, 2.0, null));

        assertRule("ACTIVITY_EXISTS", () -> workers.addActivity(new ActivityForm(1, TODAY, 1.0, null)));
        assertRule("INVALID_INPUT", () -> workers.addActivity(new ActivityForm(1, TODAY.plusDays(1), 1.0, null)));
        assertRule("INVALID_INPUT", () -> workers.addActivity(new ActivityForm(1, TODAY.minusDays(1), 0.0, null)));
        assertRule("INVALID_INPUT", () -> workers.addActivity(new ActivityForm(1, TODAY.minusDays(1), 9.0, null)));
        assertRule("INVALID_INPUT", () -> workers.addActivity(new ActivityForm(1, null, 1.0, null)));
        assertRule("VOLUNTEER_NOT_FOUND", () -> workers.addActivity(new ActivityForm(99, TODAY.minusDays(1), 1.0, null)));
        assertRule("VOLUNTEER_NOT_FOUND", () -> workers.activities(99));
    }

    @Test
    void volunteerManagerCanChange() {
        workers.createVolunteer(new VolunteerForm(null, "봉사자", null, 9001));
        VolunteerView v = workers.updateVolunteer(new VolunteerForm(1, "봉사자", "010-9999-8888", 9003));
        assertEquals(9003, v.managerId());
        assertEquals("직원삼", v.managerName());
        assertEquals("010-9999-8888", v.phone());
        assertRule("MANAGER_NOT_FOUND", () -> workers.updateVolunteer(new VolunteerForm(1, "봉사자", null, 7777)));
        assertRule("VOLUNTEER_NOT_FOUND", () -> workers.updateVolunteer(new VolunteerForm(9, "봉사자", null, 9001)));
        assertRule("INVALID_INPUT", () -> workers.createVolunteer(new VolunteerForm(null, "봉사자", null, null)));
    }
}
