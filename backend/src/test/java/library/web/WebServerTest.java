package library.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import library.TestDatabase;
import library.dao.BookDao;
import library.db.Database;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WebServerTest {
    private static final String STAFF_ID = "9001";
    private static final String MEMBER_ID = "M001";

    private final HttpClient client = HttpClient.newHttpClient();
    private Database db;
    private WebServer server;

    @BeforeEach
    void setUp() throws IOException {
        db = TestDatabase.fresh();
        server = WebServer.start(db, Path.of("..", "web"), 0);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    private HttpRequest.Builder request(String path, String cookie) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path));
        if (cookie != null) {
            b.header("Cookie", cookie);
        }
        return b;
    }

    private HttpResponse<String> send(HttpRequest req) throws Exception {
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> get(String path) throws Exception {
        return get(path, null);
    }

    private HttpResponse<String> get(String path, String cookie) throws Exception {
        return send(request(path, cookie).GET().build());
    }

    private HttpResponse<String> post(String path, String json, String cookie) throws Exception {
        return send(request(path, cookie)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build());
    }

    /** 로그인하고 다음 요청에 붙일 Cookie 헤더 값을 돌려준다. */
    private String login(String id) throws Exception {
        HttpResponse<String> res = post("/api/auth/login", "{\"id\":\"" + id + "\"}", null);
        assertEquals(200, res.statusCode(), res.body());
        String setCookie = res.headers().firstValue("Set-Cookie").orElseThrow();
        return setCookie.substring(0, setCookie.indexOf(';'));
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static Set<String> ids(HttpResponse<String> res) {
        Set<String> ids = new HashSet<>();
        for (JsonElement e : JsonParser.parseString(res.body()).getAsJsonArray()) {
            ids.add(e.getAsJsonObject().get("bookId").getAsString());
        }
        return ids;
    }

    private static void assertError(HttpResponse<String> res, int status, String code) {
        assertEquals(status, res.statusCode(), res.body());
        assertTrue(res.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        JsonObject error = JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonObject("error");
        assertEquals(code, error.get("code").getAsString());
        assertTrue(!error.get("message").getAsString().isBlank());
    }

    // ---- 검색 (누구나) ----

    @Test
    void userSearchWithKoreanKeyword() throws Exception {
        HttpResponse<String> res = get("/api/user/books?q=" + enc("데이터"));
        assertEquals(200, res.statusCode());
        assertTrue(res.headers().firstValue("Content-Type").orElse("").contains("utf-8"));
        assertEquals(Set.of("T001", "T002"), ids(res));
    }

    @Test
    void bookJsonCarriesStatusAndLabel() throws Exception {
        JsonArray books = JsonParser.parseString(get("/api/user/books?q=T002").body()).getAsJsonArray();
        assertEquals(1, books.size());
        JsonObject b = books.get(0).getAsJsonObject();
        assertEquals("T002", b.get("bookId").getAsString());
        assertEquals("BORROWED", b.get("status").getAsString());
        assertEquals("대출 중", b.get("statusLabel").getAsString());
        assertEquals("과학", b.get("genreName").getAsString());
    }

    @Test
    void searchByGenre() throws Exception {
        assertEquals(Set.of("T003"), ids(get("/api/user/books?genre=3")));
        assertEquals(Set.of("T001", "T002", "T006"), ids(get("/api/staff/books?genre=2", login(STAFF_ID))));
    }

    @Test
    void nonNumericGenreIsBadRequest() throws Exception {
        assertError(get("/api/user/books?genre=abc"), 400, "INVALID_INPUT");
    }

    @Test
    void genresAreListedForBothSites() throws Exception {
        assertEquals(3, JsonParser.parseString(get("/api/user/genres").body()).getAsJsonArray().size());
        String staff = login(STAFF_ID);
        assertEquals(3, JsonParser.parseString(get("/api/staff/genres", staff).body()).getAsJsonArray().size());
    }

    // ---- 로그인과 권한 ----

    @Test
    void staffLoginReturnsIdentityAndSafeCookie() throws Exception {
        HttpResponse<String> res = post("/api/auth/login", "{\"id\":\" 9001 \"}", null);
        assertEquals(200, res.statusCode(), res.body());
        JsonObject who = JsonParser.parseString(res.body()).getAsJsonObject();
        assertEquals("STAFF", who.get("role").getAsString());
        assertEquals("9001", who.get("id").getAsString());
        assertEquals("직원일", who.get("name").getAsString());
        assertEquals("열람봉사과", who.get("department").getAsString());
        String cookie = res.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cookie.startsWith("lib_session="), cookie);
        assertTrue(cookie.contains("HttpOnly"), cookie);
        assertTrue(cookie.contains("SameSite=Strict"), cookie);
    }

    @Test
    void unknownIdCannotLogIn() throws Exception {
        assertError(post("/api/auth/login", "{\"id\":\"NOPE\"}", null), 401, "UNKNOWN_ID");
        assertError(post("/api/auth/login", "{\"id\":\"\"}", null), 400, "INVALID_INPUT");
    }

    @Test
    void meReflectsTheSession() throws Exception {
        assertEquals("null", get("/api/auth/me").body());
        JsonObject who = JsonParser.parseString(get("/api/auth/me", login(MEMBER_ID)).body()).getAsJsonObject();
        assertEquals("MEMBER", who.get("role").getAsString());
        assertEquals("홍길동", who.get("name").getAsString());
        assertEquals("null", get("/api/auth/me", "lib_session=forged-value").body());
    }

    @Test
    void staffApiNeedsLogin() throws Exception {
        assertError(get("/api/staff/books"), 401, "LOGIN_REQUIRED");
        assertError(post("/api/staff/books", "{\"bookId\":\"T300\",\"title\":\"x\"}", null), 401, "LOGIN_REQUIRED");
    }

    @Test
    void memberCannotUseStaffApi() throws Exception {
        String member = login(MEMBER_ID);
        assertError(get("/api/staff/books", member), 403, "STAFF_ONLY");
        assertError(post("/api/staff/books", "{\"bookId\":\"T300\",\"title\":\"x\"}", member), 403, "STAFF_ONLY");
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        String staff = login(STAFF_ID);
        HttpResponse<String> res = post("/api/auth/logout", "{}", staff);
        assertEquals(200, res.statusCode());
        assertTrue(res.headers().firstValue("Set-Cookie").orElse("").contains("Max-Age=0"));
        assertError(get("/api/staff/books", staff), 401, "LOGIN_REQUIRED");
    }

    @Test
    void crossSitePostIsRejected() throws Exception {
        HttpResponse<String> res = send(request("/api/auth/login", null)
                .header("Content-Type", "application/json")
                .header("Origin", "http://evil.example")
                .POST(HttpRequest.BodyPublishers.ofString("{\"id\":\"9001\"}")).build());
        assertError(res, 403, "BAD_ORIGIN");
    }

    // ---- 도서 등록 (직원) ----

    @Test
    void staffRegistersABook() throws Exception {
        HttpResponse<String> res = post("/api/staff/books", """
                {"bookId":"T300","isbn":"979-0-00-000030-0","title":"웹으로 등록한 책",
                 "author":"저자","publisher":"출판사","storageRoom":"제1자료실","genreId":1}
                """, login(STAFF_ID));
        assertEquals(201, res.statusCode(), res.body());
        JsonObject b = JsonParser.parseString(res.body()).getAsJsonObject();
        assertEquals("9790000000300", b.get("isbn").getAsString());
        assertEquals("AVAILABLE", b.get("status").getAsString());
        assertEquals("웹으로 등록한 책", new BookDao(db).findById("T300").orElseThrow().title());
    }

    @Test
    void registrationErrors() throws Exception {
        String staff = login(STAFF_ID);
        assertError(post("/api/staff/books", "{\"bookId\":\"T001\",\"title\":\"중복\"}", staff), 409, "DUPLICATE_BOOK");
        assertError(post("/api/staff/books", "{\"bookId\":\"T301\"}", staff), 400, "INVALID_INPUT");
        assertError(post("/api/staff/books", "{\"bookId\":\"T301\",\"title\":\"x\",\"genreId\":\"abc\"}", staff),
                400, "INVALID_INPUT");
        assertError(post("/api/staff/books", "{not json", staff), 400, "INVALID_INPUT");
        assertError(post("/api/staff/books", "", staff), 400, "INVALID_INPUT");
    }

    @Test
    void userSiteCannotRegisterBooks() throws Exception {
        assertError(post("/api/user/books", "{\"bookId\":\"T302\",\"title\":\"x\"}", null), 405, "METHOD_NOT_ALLOWED");
    }

    // ---- 내 서재 (회원) ----

    @Test
    void memberSeesOwnLibraryWithDatesAndPolicy() throws Exception {
        HttpResponse<String> res = get("/api/user/my", login(MEMBER_ID));
        assertEquals(200, res.statusCode(), res.body());
        JsonObject my = JsonParser.parseString(res.body()).getAsJsonObject();
        assertEquals("M001", my.getAsJsonObject("member").get("memberId").getAsString());
        assertEquals("OK", my.get("borrowCheck").getAsString());
        assertEquals("대출 가능", my.get("borrowCheckLabel").getAsString());
        assertTrue(my.get("penaltyUntil").isJsonNull());
        JsonObject loan = my.getAsJsonArray("loans").get(0).getAsJsonObject();
        assertEquals("T002", loan.get("bookId").getAsString());
        assertTrue(loan.get("dueDate").getAsString().matches("\\d{4}-\\d{2}-\\d{2}"), loan.toString());
        assertEquals(7, loan.get("daysLeft").getAsInt());
        assertEquals(2, my.getAsJsonObject("policy").get("maxBooks").getAsInt());
    }

    @Test
    void myLibraryIsForMembersOnly() throws Exception {
        assertError(get("/api/user/my"), 401, "LOGIN_REQUIRED");
        assertError(get("/api/user/my", login(STAFF_ID)), 403, "MEMBER_ONLY");
    }

    @Test
    void memberRenewsOwnBookOnly() throws Exception {
        HttpResponse<String> res = post("/api/user/my/renew", "{\"bookId\":\"T002\"}", login(MEMBER_ID));
        assertEquals(200, res.statusCode(), res.body());
        assertEquals(1, JsonParser.parseString(res.body()).getAsJsonObject().get("renewCount").getAsInt());
        assertError(post("/api/user/my/renew", "{\"bookId\":\"T002\"}", login("M002")), 403, "NOT_YOUR_LOAN");
    }

    // ---- 대출·반납 데스크 (직원) ----

    @Test
    void staffLendsReturnsAndRenews() throws Exception {
        String staff = login(STAFF_ID);
        HttpResponse<String> lent = post("/api/staff/loans", "{\"memberId\":\"M002\",\"bookId\":\"T001\"}", staff);
        assertEquals(201, lent.statusCode(), lent.body());
        assertEquals(14, JsonParser.parseString(lent.body()).getAsJsonObject().get("daysLeft").getAsInt());

        HttpResponse<String> renewed = post("/api/staff/renewals", "{\"bookId\":\"T001\"}", staff);
        assertEquals(21, JsonParser.parseString(renewed.body()).getAsJsonObject().get("daysLeft").getAsInt());

        HttpResponse<String> returned = post("/api/staff/returns", "{\"bookId\":\"T001\"}", staff);
        assertEquals(200, returned.statusCode(), returned.body());
        JsonObject r = JsonParser.parseString(returned.body()).getAsJsonObject();
        assertEquals(0, r.get("overdueDays").getAsInt());
        assertTrue(r.get("penaltyUntil").isJsonNull());
    }

    @Test
    void deskErrorsCarryCodes() throws Exception {
        String staff = login(STAFF_ID);
        assertError(post("/api/staff/loans", "{\"memberId\":\"M002\",\"bookId\":\"T003\"}", staff), 409, "BOOK_NOT_AVAILABLE");
        assertError(post("/api/staff/loans", "{\"memberId\":\"NOPE\",\"bookId\":\"T001\"}", staff), 404, "MEMBER_NOT_FOUND");
        assertError(post("/api/staff/returns", "{\"bookId\":\"T001\"}", staff), 409, "NOT_BORROWED");
        assertError(post("/api/staff/loans", "{\"memberId\":\"M002\",\"bookId\":\"T001\"}", login(MEMBER_ID)),
                403, "STAFF_ONLY");
    }

    @Test
    void overdueListIsJsonArray() throws Exception {
        HttpResponse<String> res = get("/api/staff/overdue", login(STAFF_ID));
        assertEquals(200, res.statusCode(), res.body());
        assertEquals(0, JsonParser.parseString(res.body()).getAsJsonArray().size());
    }

    // ---- 회원 관리 (직원) ----

    @Test
    void staffManagesMembers() throws Exception {
        String staff = login(STAFF_ID);
        HttpResponse<String> created = post("/api/staff/members",
                "{\"memberId\":\"M003\",\"memberName\":\"박철수\",\"phoneNumber\":\"010-1111-2222\"}", staff);
        assertEquals(201, created.statusCode(), created.body());

        HttpResponse<String> updated = send(request("/api/staff/member", staff)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(
                        "{\"memberId\":\"M003\",\"memberName\":\"박영수\",\"phoneNumber\":null}", StandardCharsets.UTF_8))
                .build());
        assertEquals(200, updated.statusCode(), updated.body());
        assertEquals("박영수", JsonParser.parseString(updated.body()).getAsJsonObject().get("memberName").getAsString());

        JsonArray borrowing = JsonParser.parseString(get("/api/staff/members?filter=borrowing", staff).body())
                .getAsJsonArray();
        assertEquals(1, borrowing.size());
        assertEquals("M001", borrowing.get(0).getAsJsonObject().get("memberId").getAsString());

        JsonObject detail = JsonParser.parseString(get("/api/staff/member?id=M001", staff).body()).getAsJsonObject();
        assertEquals(1, detail.getAsJsonArray("loans").size());

        assertError(get("/api/staff/member?id=NOPE", staff), 404, "MEMBER_NOT_FOUND");
        assertError(post("/api/staff/members", "{\"memberId\":\"1234\",\"memberName\":\"x\"}", staff), 400, "INVALID_INPUT");
    }

    // ---- 2단계-나: 도서 관리, 추천, 희망 도서 ----

    private HttpResponse<String> put(String path, String json, String cookie) throws Exception {
        return send(request(path, cookie).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build());
    }

    @Test
    void staffEditsBookAndChangesStatus() throws Exception {
        String staff = login(STAFF_ID);
        HttpResponse<String> edited = put("/api/staff/book",
                "{\"bookId\":\"T001\",\"title\":\"데이터베이스 개론 2판\",\"classification\":\"005\"}", staff);
        assertEquals(200, edited.statusCode(), edited.body());

        HttpResponse<String> lost = post("/api/staff/book/status", "{\"bookId\":\"T001\",\"status\":\"LOST\"}", staff);
        assertEquals("LOST", JsonParser.parseString(lost.body()).getAsJsonObject().get("status").getAsString());

        JsonObject d = JsonParser.parseString(get("/api/staff/book?id=T001", staff).body()).getAsJsonObject();
        assertEquals("005", d.get("classification").getAsString());
        assertEquals("분실", d.getAsJsonObject("book").get("statusLabel").getAsString());
        assertTrue(d.get("lostDate").getAsString().matches("\\d{4}-\\d{2}-\\d{2}"));

        assertError(post("/api/staff/book/status", "{\"bookId\":\"T002\",\"status\":\"LOST\"}", staff),
                409, "BOOK_ON_LOAN");
        assertError(put("/api/staff/book", "{\"bookId\":\"T001\",\"title\":\"x\"}", login(MEMBER_ID)), 403, "STAFF_ONLY");
    }

    @Test
    void recommendationsAreManagedByStaffAndShownToEveryone() throws Exception {
        String staff = login(STAFF_ID);
        HttpResponse<String> added = post("/api/staff/recommendations", "{\"bookId\":\"T001\",\"comment\":\"추천\"}", staff);
        assertEquals(200, added.statusCode(), added.body());
        assertEquals("직원일", JsonParser.parseString(added.body()).getAsJsonObject().get("employeeName").getAsString());

        JsonArray list = JsonParser.parseString(get("/api/user/recommendations").body()).getAsJsonArray();
        assertEquals(1, list.size());
        assertEquals("대출 가능", list.get(0).getAsJsonObject().get("statusLabel").getAsString());

        HttpResponse<String> removed = send(request("/api/staff/recommendation?bookId=T001", staff).DELETE().build());
        assertEquals(200, removed.statusCode(), removed.body());
        assertEquals(0, JsonParser.parseString(get("/api/user/recommendations").body()).getAsJsonArray().size());
        assertEquals(200, get("/api/user/popular").statusCode());
    }

    @Test
    void memberRequestsAndStaffRejectsOrAcquires() throws Exception {
        String member = login(MEMBER_ID);
        HttpResponse<String> created = post("/api/user/my/requests", "{\"title\":\"불편한 편의점\"}", member);
        assertEquals(201, created.statusCode(), created.body());
        int id = JsonParser.parseString(created.body()).getAsJsonObject().get("requestId").getAsInt();
        post("/api/user/my/requests", "{\"title\":\"다른 책\"}", member);
        assertError(post("/api/user/my/requests", "{\"title\":\"데이터베이스 개론\"}", member), 409, "ALREADY_OWNED");
        assertError(post("/api/user/my/requests", "{\"title\":\"x\"}", null), 401, "LOGIN_REQUIRED");

        String staff = login(STAFF_ID);
        assertEquals(2, JsonParser.parseString(get("/api/staff/requests?status=REQUESTED", staff).body())
                .getAsJsonArray().size());
        HttpResponse<String> rejected = post("/api/staff/requests/reject",
                "{\"requestId\":" + id + ",\"reason\":\"예산 부족\"}", staff);
        assertEquals("REJECTED", JsonParser.parseString(rejected.body()).getAsJsonObject().get("status").getAsString());

        post("/api/staff/books", "{\"bookId\":\"T500\",\"title\":\"다른 책\",\"donorId\":\"M002\"}", staff);
        JsonArray mine = JsonParser.parseString(get("/api/user/my/requests", member).body()).getAsJsonArray();
        assertEquals(2, mine.size());
        assertTrue(mine.toString().contains("\"ACQUIRED\""), mine.toString());
        JsonObject donated = JsonParser.parseString(get("/api/staff/book?id=T500", staff).body()).getAsJsonObject();
        assertEquals("김영희", donated.getAsJsonObject("donation").get("donorName").getAsString());
    }

    @Test
    void memberReservesAndStaffSeesAndCancels() throws Exception {
        String tomorrow = java.time.LocalDate.now().plusDays(1).toString();
        assertEquals(2, JsonParser.parseString(get("/api/user/rooms").body()).getAsJsonArray().size());
        assertEquals(3, JsonParser.parseString(get("/api/user/teamrooms?date=" + tomorrow).body())
                .getAsJsonObject().getAsJsonArray("rooms").size());
        assertEquals(1, JsonParser.parseString(get("/api/user/media?q=" + enc("시험영화3")).body())
                .getAsJsonArray().size());
        assertEquals(3, JsonParser.parseString(get("/api/user/reservation-rules").body())
                .getAsJsonObject().getAsJsonArray("kinds").size());

        String seat = "{\"facilityId\":1,\"seatNumber\":2,\"start\":\"" + tomorrow + "T10:00\",\"hours\":2}";
        assertError(post("/api/user/reservations/seat", seat, null), 401, "LOGIN_REQUIRED");
        String member = login(MEMBER_ID);
        HttpResponse<String> created = post("/api/user/reservations/seat", seat, member);
        assertEquals(201, created.statusCode(), created.body());
        JsonObject r = JsonParser.parseString(created.body()).getAsJsonObject();
        assertEquals("UPCOMING", r.get("state").getAsString());
        assertEquals(tomorrow + "T12:00", r.get("end").getAsString());
        assertError(post("/api/user/reservations/seat", seat, login("M002")), 409, "SEAT_TAKEN");
        assertEquals("[2]", get("/api/user/rooms/seats?facilityId=1&hours=1&start=" + tomorrow + "T11:00").body());
        assertError(get("/api/user/rooms/seats?facilityId=1&hours=1&start=tomorrow"), 400, "INVALID_INPUT");

        String media = "{\"mediaId\":1,\"start\":\"" + tomorrow + "T15:00\",\"hours\":1}";
        assertEquals(201, post("/api/user/reservations/media", media, member).statusCode());
        assertEquals(2, JsonParser.parseString(get("/api/user/my/reservations", member).body()).getAsJsonArray().size());

        String staff = login(STAFF_ID);
        assertError(post("/api/user/reservations/seat", seat, staff), 403, "MEMBER_ONLY");
        JsonArray day = JsonParser.parseString(get("/api/staff/reservations?date=" + tomorrow, staff).body())
                .getAsJsonArray();
        assertEquals(2, day.size());
        assertEquals("홍길동", day.get(0).getAsJsonObject().get("memberName").getAsString());
        assertError(get("/api/staff/reservations", member), 403, "STAFF_ONLY");

        int id = r.get("id").getAsInt();
        HttpResponse<String> canceled = post("/api/staff/reservations/cancel",
                "{\"kind\":\"SEAT\",\"id\":" + id + "}", staff);
        assertEquals("CANCELED", JsonParser.parseString(canceled.body()).getAsJsonObject().get("action").getAsString());
        assertEquals(1, JsonParser.parseString(get("/api/user/my/reservations", member).body()).getAsJsonArray().size());
    }

    @Test
    void staffRegistersAndEditsFacilities() throws Exception {
        String staff = login(STAFF_ID);
        JsonObject all = JsonParser.parseString(get("/api/staff/facility-admin", staff).body()).getAsJsonObject();
        assertEquals("직원일", all.getAsJsonArray("facilities").get(0).getAsJsonObject().get("managerName").getAsString());
        assertEquals(3, all.getAsJsonArray("teamRooms").size());
        assertEquals(3, all.getAsJsonArray("employees").size());
        assertEquals("[\"DVD\",\"블루레이\"]", all.getAsJsonArray("mediaTypes").toString());

        HttpResponse<String> room = post("/api/staff/facilities",
                "{\"name\":\"제3열람실\",\"location\":\"4층\",\"managerId\":9002,\"totalSeats\":8}", staff);
        assertEquals(201, room.statusCode(), room.body());
        assertEquals(3, JsonParser.parseString(room.body()).getAsJsonObject().get("facilityId").getAsInt());
        assertEquals(3, JsonParser.parseString(get("/api/user/rooms").body()).getAsJsonArray().size());
        assertError(put("/api/staff/facilities", "{\"facilityId\":3,\"name\":\"제3열람실\",\"managerId\":7777,"
                + "\"totalSeats\":8}", staff), 400, "MANAGER_NOT_FOUND");

        HttpResponse<String> closed = put("/api/staff/teamrooms",
                "{\"teamRoomId\":1,\"name\":\"시험팀룸A\",\"capacity\":6,\"open\":false}", staff);
        assertEquals(200, closed.statusCode(), closed.body());
        assertFalse(JsonParser.parseString(closed.body()).getAsJsonObject().get("open").getAsBoolean());
        assertEquals(201, post("/api/staff/media", "{\"type\":\"오디오북\",\"title\":\"시험낭독\"}", staff).statusCode());
        assertEquals(201, post("/api/staff/media-seats", "{\"type\":\"오디오북\",\"location\":\"안쪽\"}", staff)
                .statusCode());
        assertEquals(200, put("/api/staff/media-seats", "{\"seatNumber\":3,\"type\":\"오디오북\",\"location\":\"창가\"}",
                staff).statusCode());
        assertEquals(200, put("/api/staff/media", "{\"mediaId\":4,\"type\":\"오디오북\",\"title\":\"시험낭독2\"}",
                staff).statusCode());

        String member = login(MEMBER_ID);
        assertError(get("/api/staff/facility-admin", member), 403, "STAFF_ONLY");
        assertError(post("/api/staff/teamrooms", "{\"name\":\"x\",\"capacity\":4}", member), 403, "STAFF_ONLY");
    }

    @Test
    void memberAppliesForAnEventThatStaffManages() throws Exception {
        String staff = login(STAFF_ID);
        String date = java.time.LocalDate.now().plusDays(7).toString();
        HttpResponse<String> created = post("/api/staff/events", "{\"name\":\"시험 강연\",\"typeId\":1,\"date\":\""
                + date + "\",\"startTime\":\"19:00\",\"location\":\"강당\",\"capacity\":1}", staff);
        assertEquals(201, created.statusCode(), created.body());
        int id = JsonParser.parseString(created.body()).getAsJsonObject().get("eventId").getAsInt();
        assertError(post("/api/staff/events", "{\"name\":\"x\",\"typeId\":1}", staff), 400, "INVALID_INPUT");

        JsonObject listed = JsonParser.parseString(get("/api/user/events").body()).getAsJsonArray().get(0).getAsJsonObject();
        assertEquals("OPEN", listed.get("status").getAsString());
        assertEquals("19:00", listed.get("startTime").getAsString());
        String apply = "{\"eventId\":" + id + "}";
        assertError(post("/api/user/events/apply", apply, null), 401, "LOGIN_REQUIRED");
        String member = login(MEMBER_ID);
        HttpResponse<String> applied = post("/api/user/events/apply", apply, member);
        assertEquals(201, applied.statusCode(), applied.body());
        assertEquals("FULL", JsonParser.parseString(applied.body()).getAsJsonObject().get("status").getAsString());
        assertError(post("/api/user/events/apply", apply, login("M002")), 409, "FULL");
        assertEquals(1, JsonParser.parseString(get("/api/user/my/events", member).body()).getAsJsonArray().size());

        JsonArray applicants = JsonParser.parseString(get("/api/staff/event/applicants?id=" + id, staff).body()).getAsJsonArray();
        assertEquals("홍길동", applicants.get(0).getAsJsonObject().get("memberName").getAsString());
        assertError(send(request("/api/staff/event?id=" + id, staff).DELETE().build()), 409, "HAS_APPLICANTS");
        assertEquals(200, post("/api/user/events/cancel", apply, member).statusCode());
        assertEquals(200, send(request("/api/staff/event?id=" + id, staff).DELETE().build()).statusCode());
        assertEquals(2, JsonParser.parseString(get("/api/staff/event-admin", staff).body()).getAsJsonObject()
                .getAsJsonArray("types").size());
        assertError(get("/api/staff/event-admin", member), 403, "STAFF_ONLY");
    }

    @Test
    void lostItemsArePublicOnlyWhileKept() throws Exception {
        String staff = login(STAFF_ID);
        HttpResponse<String> created = post("/api/staff/lost-items", "{\"type\":\"우산\",\"foundLocation\":\"로비\"}", staff);
        assertEquals(201, created.statusCode(), created.body());
        int id = JsonParser.parseString(created.body()).getAsJsonObject().get("lostItemId").getAsInt();
        JsonObject shown = JsonParser.parseString(get("/api/user/lost-items?q=" + enc("우산")).body())
                .getAsJsonArray().get(0).getAsJsonObject();
        assertFalse(shown.has("note"));

        HttpResponse<String> returned = put("/api/staff/lost-items", "{\"lostItemId\":" + id
                + ",\"type\":\"우산\",\"foundLocation\":\"로비\",\"status\":\"RETURNED\",\"note\":\"본인 확인\"}", staff);
        assertEquals(200, returned.statusCode(), returned.body());
        assertEquals("[]", get("/api/user/lost-items").body());
        assertEquals(1, JsonParser.parseString(get("/api/staff/lost-items?status=RETURNED", staff).body()).getAsJsonArray().size());
        assertError(post("/api/staff/lost-items", "{\"type\":\"x\",\"foundLocation\":\"y\"}", login(MEMBER_ID)), 403, "STAFF_ONLY");
    }

    @Test
    void hrIsOnlyForHrDepartment() throws Exception {
        String clerk = login(STAFF_ID);
        String hr = login("9003");
        assertFalse(JsonParser.parseString(get("/api/auth/me", clerk).body()).getAsJsonObject().get("hr").getAsBoolean());
        assertTrue(JsonParser.parseString(get("/api/auth/me", hr).body()).getAsJsonObject().get("hr").getAsBoolean());

        assertError(get("/api/staff/hr/staff", clerk), 403, "HR_ONLY");
        assertError(post("/api/staff/hr/vacations", "{}", clerk), 403, "HR_ONLY");
        assertError(get("/api/staff/hr/workers", login(MEMBER_ID)), 403, "STAFF_ONLY");

        JsonObject staff = JsonParser.parseString(get("/api/staff/hr/staff", hr).body()).getAsJsonObject();
        assertEquals(3, staff.getAsJsonArray("employees").size());
        assertTrue(staff.getAsJsonArray("departments").get(1).getAsJsonObject().get("hrAccess").getAsBoolean());

        HttpResponse<String> leave = post("/api/staff/hr/vacations",
                "{\"employeeId\":9001,\"startDate\":\"2030-02-01\",\"endDate\":\"2030-02-03\",\"reason\":\"연차\"}", hr);
        assertEquals(201, leave.statusCode(), leave.body());
        assertEquals(3, JsonParser.parseString(leave.body()).getAsJsonObject().get("days").getAsInt());
        int id = JsonParser.parseString(leave.body()).getAsJsonObject().get("vacationId").getAsInt();
        assertError(put("/api/staff/hr/employees",
                "{\"employeeId\":9003,\"name\":\"직원삼\",\"departmentId\":1,\"salary\":36000000}", hr), 409, "SELF_DEPARTMENT");
        assertEquals(200, send(request("/api/staff/hr/vacation?id=" + id, hr).DELETE().build()).statusCode());

        HttpResponse<String> volunteer = post("/api/staff/hr/volunteers", "{\"name\":\"봉사자\",\"managerId\":9001}", hr);
        assertEquals(201, volunteer.statusCode(), volunteer.body());
        HttpResponse<String> activity = post("/api/staff/hr/volunteer/activities",
                "{\"workerId\":1,\"date\":\"2026-01-05\",\"hours\":2.5}", hr);
        assertEquals(201, activity.statusCode(), activity.body());
        assertEquals(2.5, JsonParser.parseString(get("/api/staff/hr/workers", hr).body()).getAsJsonObject()
                .getAsJsonArray("volunteers").get(0).getAsJsonObject().get("totalHours").getAsDouble());
    }

    @Test
    void unknownApiIsJson404() throws Exception {
        assertError(get("/api/user/nope"), 404, "NOT_FOUND");
        assertError(get("/api/nope"), 404, "NOT_FOUND");
    }

    // ---- 화면 파일 ----

    @Test
    void servesUserSiteAndCommonFilesToEveryone() throws Exception {
        HttpResponse<String> user = get("/");
        assertEquals(200, user.statusCode());
        assertTrue(user.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertTrue(user.body().contains("새봄도서관"));
        assertEquals(200, get("/faq.js").statusCode());
        assertEquals(200, get("/login.html").statusCode());

        HttpResponse<String> js = get("/common/api.js");
        assertEquals(200, js.statusCode());
        assertTrue(js.headers().firstValue("Content-Type").orElse("").startsWith("text/javascript"));
    }

    @Test
    void staffPagesNeedStaffLogin() throws Exception {
        HttpResponse<String> anonymous = get("/staff/");
        assertEquals(302, anonymous.statusCode());
        assertEquals("/login.html?next=%2Fstaff%2F", anonymous.headers().firstValue("Location").orElse(""));

        HttpResponse<String> member = get("/staff/books.js", login(MEMBER_ID));
        assertEquals(302, member.statusCode());
        assertEquals("/login.html?next=%2Fstaff%2F&reason=forbidden", member.headers().firstValue("Location").orElse(""));

        HttpResponse<String> staff = get("/staff/", login(STAFF_ID));
        assertEquals(200, staff.statusCode());
        assertTrue(staff.body().contains("업무"));
    }

    @Test
    void staffWithoutSlashRedirects() throws Exception {
        HttpResponse<String> res = get("/staff");
        assertEquals(301, res.statusCode());
        assertEquals("/staff/", res.headers().firstValue("Location").orElse(""));
    }

    @Test
    void cannotEscapeTheWebFolder() throws Exception {
        String staff = login(STAFF_ID);
        assertEquals(404, get("/%2e%2e/backend/db.properties").statusCode());
        assertEquals(404, get("/staff/%2e%2e/%2e%2e/backend/db.properties", staff).statusCode());
        assertEquals(404, get("/no-such-page.html").statusCode());
    }
}
