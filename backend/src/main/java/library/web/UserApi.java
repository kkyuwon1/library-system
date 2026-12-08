package library.web;

import library.model.Identity;
import library.service.BookService;
import library.service.DesiredBookService;
import library.service.EventService;
import library.service.LostItemService;
import library.service.LoanService;
import java.time.LocalDateTime;
import library.service.RecommendationService;
import library.service.ReservationService;
import library.service.ServiceException;
import library.service.ServiceException.Kind;

/**
 * 이용자 사이트가 쓰는 API (/api/user/...).
 * 검색·추천·인기 도서는 로그인 없이 누구나 쓰고, 내 서재(/my...)는 회원으로 로그인해야 쓴다.
 */
final class UserApi extends ApiHandler {

    /** 내 서재 요청에서 연장할 책. */
    private record RenewRequest(String bookId) {
    }

    private record WishRequest(String title, String author, String publisher) {
    }

    private record SeatRequest(Integer facilityId, Integer seatNumber, LocalDateTime start, Integer hours) {
    }

    private record TeamRoomRequest(Integer teamRoomId, LocalDateTime start, Integer hours, Integer headcount) {
    }

    private record MediaRequest(Integer mediaId, LocalDateTime start, Integer hours) {
    }

    /** 행사 신청·취소 요청. */
    private record EventRequest(Integer eventId) {
    }

    /** 예약 취소 요청. kind: SEAT, TEAMROOM, MEDIA */
    record CancelRequest(String kind, Integer id) {
    }

    /** 취소 결과 JSON */
    record CancelView(String action, ReservationView reservation) {
        static CancelView of(ReservationService.CancelResult r, LocalDateTime now) {
            return new CancelView(r.action(), ReservationView.of(r.reservation(), now));
        }
    }

    UserApi(BookService books, LoanService loans, RecommendationService picks, DesiredBookService wishes,
            ReservationService rooms, EventService events, LostItemService lost, Sessions sessions) {
        super("/api/user", sessions, null);
        // 행사·습득물 (조회는 누구나, 신청·취소는 회원)
        route("GET", "/events", r -> Reply.ok(events.upcoming()));
        route("GET", "/my/events", r -> Reply.ok(events.mine(memberId(r))));
        route("POST", "/events/apply", r -> {
            String me = memberId(r);
            return Reply.created(events.apply(me, r.x().body(EventRequest.class).eventId()));
        });
        route("POST", "/events/cancel", r -> {
            String me = memberId(r);
            events.cancel(me, r.x().body(EventRequest.class).eventId());
            return Reply.ok(new Done(true));
        });
        route("GET", "/lost-items", r -> Reply.ok(lost.publicList(r.x().param("q"))));

        route("GET", "/books", r -> Reply.ok(
                books.search(r.x().param("q"), r.x().intParam("genre")).stream().map(BookView::of).toList()));
        route("GET", "/genres", r -> Reply.ok(books.genres()));
        route("GET", "/recommendations", r -> Reply.ok(picks.list().stream().map(RecommendationView::of).toList()));
        route("GET", "/popular", r -> Reply.ok(picks.popular()));

        route("GET", "/my", r -> Reply.ok(MemberDetailView.of(loans.detail(memberId(r)), loans.policy())));
        route("POST", "/my/renew", r -> {
            String me = memberId(r);
            return Reply.ok(loans.renew(r.x().body(RenewRequest.class).bookId(), me));
        });
        route("GET", "/my/requests", r -> Reply.ok(wishes.mine(memberId(r))));

        // 시설 예약: 조회는 누구나, 예약·취소는 회원
        route("GET", "/reservation-rules", r -> Reply.ok(ReservationRulesView.current()));
        route("GET", "/rooms", r -> Reply.ok(rooms.rooms()));
        route("GET", "/rooms/seats", r -> Reply.ok(rooms.takenSeats(
                r.x().intParam("facilityId"), r.x().dateTimeParam("start"), r.x().intParam("hours"))));
        route("GET", "/teamrooms", r -> Reply.ok(rooms.teamRooms(r.x().dateParam("date"))));
        route("GET", "/media", r -> Reply.ok(rooms.media(r.x().param("q"))));
        route("GET", "/media/slots", r -> Reply.ok(
                rooms.mediaSlots(r.x().intParam("mediaId"), r.x().dateParam("date"))));
        route("GET", "/my/reservations", r -> {
            String me = memberId(r);
            LocalDateTime now = rooms.now();
            return Reply.ok(rooms.mine(me).stream().map(v -> ReservationView.of(v, now)).toList());
        });
        route("POST", "/reservations/seat", r -> {
            String me = memberId(r);
            SeatRequest q = r.x().body(SeatRequest.class);
            return Reply.created(ReservationView.of(
                    rooms.reserveSeat(me, q.facilityId(), q.seatNumber(), q.start(), q.hours()), rooms.now()));
        });
        route("POST", "/reservations/teamroom", r -> {
            String me = memberId(r);
            TeamRoomRequest q = r.x().body(TeamRoomRequest.class);
            return Reply.created(ReservationView.of(
                    rooms.reserveTeamRoom(me, q.teamRoomId(), q.start(), q.hours(), q.headcount()), rooms.now()));
        });
        route("POST", "/reservations/media", r -> {
            String me = memberId(r);
            MediaRequest q = r.x().body(MediaRequest.class);
            return Reply.created(ReservationView.of(
                    rooms.reserveMedia(me, q.mediaId(), q.start(), q.hours()), rooms.now()));
        });
        route("POST", "/reservations/cancel", r -> {
            String me = memberId(r);
            CancelRequest q = r.x().body(CancelRequest.class);
            return Reply.ok(CancelView.of(rooms.cancel(q.kind(), q.id(), me), rooms.now()));
        });
        route("POST", "/my/requests", r -> {
            String me = memberId(r);
            WishRequest w = r.x().body(WishRequest.class);
            return Reply.created(wishes.request(me, w.title(), w.author(), w.publisher()));
        });
    }

    private record Done(boolean done) {
    }

    /** 로그인한 회원의 ID. 로그인 안 했으면 401, 직원이면 403. */
    private static String memberId(Request r) {
        Identity who = r.who();
        if (who == null) {
            throw new ServiceException(Kind.UNAUTHORIZED, "LOGIN_REQUIRED", "로그인이 필요합니다.");
        }
        if (who.isStaff()) {
            throw new ServiceException(Kind.FORBIDDEN, "MEMBER_ONLY", "회원 전용 기능입니다. 회원ID로 로그인하세요.");
        }
        return who.id();
    }
}
