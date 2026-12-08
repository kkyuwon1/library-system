package library.web;

import library.model.BookForm;
import library.model.Member;
import library.model.Role;
import library.service.BookService;
import library.service.DesiredBookService;
import library.service.EventService;
import library.service.EventService.EventForm;
import library.service.EventService.EventTypeForm;
import library.service.HrService;
import library.service.HrService.DepartmentForm;
import library.service.HrService.EmployeeForm;
import library.service.HrService.VacationForm;
import library.service.WorkerService;
import library.service.WorkerService.ActivityForm;
import library.service.WorkerService.VolunteerForm;
import library.service.WorkerService.WorkerForm;
import library.service.LostItemService;
import library.service.LostItemService.LostItemForm;
import library.service.FacilityService;
import library.service.FacilityService.FacilityForm;
import library.service.FacilityService.MediaForm;
import library.service.FacilityService.MediaSeatForm;
import library.service.FacilityService.TeamRoomForm;
import library.service.LoanService;
import library.service.MemberService;
import library.service.RecommendationService;
import library.service.ReservationService;

/** 직원 사이트가 쓰는 API (/api/staff/...). 직원으로 로그인해야 쓸 수 있다. */
final class StaffApi extends ApiHandler {

    private record LoanRequest(String memberId, String bookId) {
    }

    private record BookIdRequest(String bookId) {
    }

    private record StatusRequest(String bookId, String status, String reason) {
    }

    private record RecommendRequest(String bookId, String comment) {
    }

    private record RejectRequest(Integer requestId, String reason) {
    }

    private record ApplicantRequest(Integer eventId, String memberId) {
    }

    /** 직원 사이트가 쓰는 서비스 묶음. */
    record Services(BookService books, LoanService loans, MemberService members, RecommendationService picks,
                    DesiredBookService wishes, ReservationService rooms, FacilityService facilities,
                    EventService events, LostItemService lost, HrService hr, WorkerService workers) {
    }

    StaffApi(Services s, Sessions sessions) {
        super("/api/staff", sessions, Role.STAFF);
        // 도서
        route("GET", "/books", r -> Reply.ok(
                s.books().search(r.x().param("q"), r.x().intParam("genre")).stream().map(BookView::of).toList()));
        route("POST", "/books", r -> Reply.created(BookView.of(s.books().register(r.x().body(BookForm.class)))));
        route("GET", "/genres", r -> Reply.ok(s.books().genres()));
        route("GET", "/book", r -> Reply.ok(BookDetailView.of(s.books().detail(r.x().param("id")))));
        route("PUT", "/book", r -> Reply.ok(BookView.of(s.books().update(r.x().body(BookForm.class)))));
        route("POST", "/book/status", r -> {
            StatusRequest req = r.x().body(StatusRequest.class);
            return Reply.ok(BookView.of(s.books().changeStatus(req.bookId(), req.status(), req.reason())));
        });

        // 추천
        route("GET", "/recommendations", r -> Reply.ok(s.picks().list().stream().map(RecommendationView::of).toList()));
        route("POST", "/recommendations", r -> {
            RecommendRequest req = r.x().body(RecommendRequest.class);
            int employeeId = Integer.parseInt(r.who().id());
            return Reply.ok(RecommendationView.of(s.picks().recommend(employeeId, req.bookId(), req.comment())));
        });
        route("DELETE", "/recommendation", r -> {
            s.picks().remove(r.x().param("bookId"));
            return Reply.ok(new Removed(true));
        });

        // 희망 도서
        route("GET", "/requests", r -> Reply.ok(s.wishes().list(r.x().param("status"))));
        route("POST", "/requests/reject", r -> {
            RejectRequest req = r.x().body(RejectRequest.class);
            return Reply.ok(s.wishes().reject(req.requestId(), req.reason()));
        });

        // 시설 예약
        route("GET", "/rooms", r -> Reply.ok(s.rooms().rooms()));
        route("GET", "/reservations", r -> {
            java.time.LocalDateTime now = s.rooms().now();
            return Reply.ok(s.rooms().onDate(r.x().dateParam("date")).stream()
                    .map(v -> ReservationView.of(v, now)).toList());
        });
        route("POST", "/reservations/cancel", r -> {
            UserApi.CancelRequest q = r.x().body(UserApi.CancelRequest.class);
            return Reply.ok(UserApi.CancelView.of(s.rooms().cancel(q.kind(), q.id(), null), s.rooms().now()));
        });

        // 시설 관리 (등록·수정)
        FacilityService f = s.facilities();
        route("GET", "/facility-admin", r -> Reply.ok(f.overview()));
        route("POST", "/facilities", r -> Reply.created(f.createFacility(r.x().body(FacilityForm.class))));
        route("PUT", "/facilities", r -> Reply.ok(f.updateFacility(r.x().body(FacilityForm.class))));
        route("POST", "/teamrooms", r -> Reply.created(f.createTeamRoom(r.x().body(TeamRoomForm.class))));
        route("PUT", "/teamrooms", r -> Reply.ok(f.updateTeamRoom(r.x().body(TeamRoomForm.class))));
        route("POST", "/media", r -> Reply.created(f.createMedia(r.x().body(MediaForm.class))));
        route("PUT", "/media", r -> Reply.ok(f.updateMedia(r.x().body(MediaForm.class))));
        route("POST", "/media-seats", r -> Reply.created(f.createMediaSeat(r.x().body(MediaSeatForm.class))));
        route("PUT", "/media-seats", r -> Reply.ok(f.updateMediaSeat(r.x().body(MediaSeatForm.class))));

        // 행사
        EventService ev = s.events();
        route("GET", "/event-admin", r -> Reply.ok(ev.admin()));
        route("POST", "/event-types", r -> Reply.created(ev.createType(r.x().body(EventTypeForm.class))));
        route("PUT", "/event-types", r -> Reply.ok(ev.updateType(r.x().body(EventTypeForm.class))));
        route("POST", "/events", r -> Reply.created(ev.createEvent(r.x().body(EventForm.class))));
        route("PUT", "/events", r -> Reply.ok(ev.updateEvent(r.x().body(EventForm.class))));
        route("DELETE", "/event", r -> {
            ev.deleteEvent(r.x().intParam("id"));
            return Reply.ok(new Removed(true));
        });
        route("GET", "/event/applicants", r -> Reply.ok(ev.applicants(r.x().intParam("id"))));
        route("POST", "/event/applicants/cancel", r -> {
            ApplicantRequest q = r.x().body(ApplicantRequest.class);
            ev.staffCancel(q.eventId(), q.memberId());
            return Reply.ok(new Removed(true));
        });

        // 습득물
        route("GET", "/lost-items", r -> Reply.ok(s.lost().list(r.x().param("status"), r.x().param("q"))));
        route("POST", "/lost-items", r -> Reply.created(s.lost().create(r.x().body(LostItemForm.class))));
        route("PUT", "/lost-items", r -> Reply.ok(s.lost().update(r.x().body(LostItemForm.class))));

        // 인사 (인사 권한 부서 전용)
        HrService hr = s.hr();
        WorkerService w = s.workers();
        hrRoute(hr, "GET", "/staff", r -> Reply.ok(hr.staff()));
        hrRoute(hr, "POST", "/departments", r -> Reply.created(hr.createDepartment(r.x().body(DepartmentForm.class))));
        hrRoute(hr, "PUT", "/departments", r -> Reply.ok(hr.updateDepartment(r.x().body(DepartmentForm.class))));
        hrRoute(hr, "POST", "/employees", r -> Reply.created(hr.createEmployee(r.x().body(EmployeeForm.class))));
        hrRoute(hr, "PUT", "/employees", r -> Reply.ok(
                hr.updateEmployee(r.x().body(EmployeeForm.class), Integer.parseInt(r.who().id()))));
        hrRoute(hr, "GET", "/vacations", r -> Reply.ok(hr.vacations(r.x().intParam("employee"))));
        hrRoute(hr, "POST", "/vacations", r -> Reply.created(hr.addVacation(r.x().body(VacationForm.class))));
        hrRoute(hr, "DELETE", "/vacation", r -> {
            hr.deleteVacation(r.x().intParam("id"));
            return Reply.ok(new Removed(true));
        });
        hrRoute(hr, "GET", "/workers", r -> Reply.ok(w.overview()));
        hrRoute(hr, "POST", "/workers", r -> Reply.created(w.createWorker(r.x().body(WorkerForm.class))));
        hrRoute(hr, "PUT", "/workers", r -> Reply.ok(w.updateWorker(r.x().body(WorkerForm.class))));
        hrRoute(hr, "POST", "/volunteers", r -> Reply.created(w.createVolunteer(r.x().body(VolunteerForm.class))));
        hrRoute(hr, "PUT", "/volunteers", r -> Reply.ok(w.updateVolunteer(r.x().body(VolunteerForm.class))));
        hrRoute(hr, "GET", "/volunteer/activities", r -> Reply.ok(w.activities(r.x().intParam("id"))));
        hrRoute(hr, "POST", "/volunteer/activities", r -> Reply.created(w.addActivity(r.x().body(ActivityForm.class))));
        hrRoute(hr, "DELETE", "/volunteer/activity", r -> {
            w.deleteActivity(r.x().intParam("id"));
            return Reply.ok(new Removed(true));
        });

        // 대출·반납·연장
        route("POST", "/loans", r -> {
            LoanRequest req = r.x().body(LoanRequest.class);
            return Reply.created(s.loans().borrow(req.memberId(), req.bookId()));
        });
        route("POST", "/returns", r -> Reply.ok(s.loans().returnBook(r.x().body(BookIdRequest.class).bookId())));
        route("POST", "/renewals", r -> Reply.ok(s.loans().renew(r.x().body(BookIdRequest.class).bookId())));
        route("GET", "/overdue", r -> Reply.ok(s.loans().overdue()));

        // 회원
        route("GET", "/members", r -> Reply.ok(s.members().list(r.x().param("q"), r.x().param("filter"))));
        route("POST", "/members", r -> Reply.created(s.members().register(r.x().body(Member.class))));
        route("GET", "/member", r -> Reply.ok(
                MemberDetailView.of(s.loans().detail(r.x().param("id")), s.loans().policy())));
        route("PUT", "/member", r -> Reply.ok(s.members().update(r.x().body(Member.class))));
    }

    /** /hr 아래 주소: 요청마다 로그인한 직원의 인사 권한을 DB 에서 확인한 뒤 처리한다. */
    private void hrRoute(HrService hr, String method, String path, Action action) {
        route(method, "/hr" + path, r -> {
            hr.requireAccess(Integer.parseInt(r.who().id()));
            return action.handle(r);
        });
    }

    private record Removed(boolean removed) {
    }
}
