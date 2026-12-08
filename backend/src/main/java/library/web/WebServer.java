package library.web;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import library.db.DataAccessException;
import library.db.Database;
import library.db.DbConfig;
import library.service.AuthService;
import library.service.BookService;
import library.service.DesiredBookService;
import library.service.EventService;
import library.service.FacilityService;
import library.service.HrService;
import library.service.LostItemService;
import library.service.WorkerService;
import library.service.LoanService;
import library.service.MemberService;
import library.service.RecommendationService;
import library.service.ReservationService;

/**
 * 홈페이지와 자바를 잇는 최소 연결부.
 * 같은 PC(127.0.0.1)에서만 접속할 수 있다. 정식 서버가 아니다.
 */
public final class WebServer {
    public static final int DEFAULT_PORT = 8080;

    private final HttpServer server;
    private final ExecutorService pool;

    private WebServer(HttpServer server, ExecutorService pool) {
        this.server = server;
        this.pool = pool;
    }

    /** port 가 0 이면 비어 있는 아무 포트나 쓴다 (테스트용). */
    public static WebServer start(Database db, Path webRoot, int port) throws IOException {
        return start(db, webRoot, port, java.time.Clock.systemDefaultZone());
    }

    /** clock: 시설 예약이 쓰는 지금 시각 (테스트에서 고정할 수 있게). */
    public static WebServer start(Database db, Path webRoot, int port, java.time.Clock clock) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        Sessions sessions = new Sessions();
        BookService books = new BookService(db);
        LoanService loans = new LoanService(db);
        MemberService members = new MemberService(db);
        RecommendationService picks = new RecommendationService(db);
        DesiredBookService wishes = new DesiredBookService(db);
        ReservationService rooms = new ReservationService(db, clock);
        FacilityService facilities = new FacilityService(db, clock);
        EventService events = new EventService(db, clock);
        LostItemService lost = new LostItemService(db, clock);
        HrService hr = new HrService(db, clock);
        WorkerService workers = new WorkerService(db, clock);
        server.createContext("/api/auth/", new AuthApi(new AuthService(db), sessions));
        server.createContext("/api/user/", new UserApi(books, loans, picks, wishes, rooms, events, lost, sessions));
        server.createContext("/api/staff/", new StaffApi(
                new StaffApi.Services(books, loans, members, picks, wishes, rooms, facilities, events, lost,
                        hr, workers), sessions));
        server.createContext("/api/", new ApiHandler("/api", sessions, null));
        server.createContext("/", new StaticFiles(webRoot, sessions));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        server.setExecutor(pool);
        server.start();
        return new WebServer(server, pool);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public void stop() {
        server.stop(0);
        pool.shutdownNow();
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        Path webRoot = Path.of("..", "web");
        if (!Files.isDirectory(webRoot)) {
            System.out.println("web 폴더를 찾지 못했습니다. backend 폴더에서 실행해 주세요.");
            return;
        }
        Database db = new Database(DbConfig.load(Path.of("db.properties")));
        try (Connection check = db.open();
             ResultSet rs = check.createStatement().executeQuery("SELECT COUNT(*) FROM information_schema.ROUTINES "
                     + "WHERE ROUTINE_SCHEMA = DATABASE() AND ROUTINE_NAME IN ('CheckCanBorrow', 'CheckBookStock', 'RefreshSeats', 'SameBook')")) {
            // 서버를 켜기 전에 MySQL 에 접속되는지, 2단계 함수·프로시저가 설치됐는지 확인한다.
            rs.next();
            if (rs.getInt(1) < 4) {
                System.out.println(db.config().name() + " 에 최신 함수·프로시저·트리거가 없습니다. 예전에 만든 DB입니다.");
                System.out.println("backend 폴더에서 다음을 실행해 다시 만들어 주세요 (샘플 데이터로 초기화됩니다):");
                System.out.println("  .\\mvnw.cmd -q compile exec:java \"-Dexec.mainClass=library.tools.SetupDb\" \"-Dexec.args=--reset\"");
                return;
            }
        } catch (DataAccessException | SQLException e) {
            System.out.println(e.getMessage());
            System.out.println("MySQL 이 켜져 있는지, backend/db.properties 의 내용이 맞는지 확인해 주세요.");
            return;
        }

        WebServer web;
        try {
            web = start(db, webRoot, port);
        } catch (BindException e) {
            System.out.println(port + "번 포트를 이미 쓰고 있습니다. 서버가 이미 켜져 있는지 확인해 주세요.");
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(web::stop));
        System.out.println("도서관 시스템 서버를 시작했습니다. (데이터베이스: " + db.config().name() + ")");
        System.out.println("  이용자 사이트: http://localhost:" + web.port() + "/");
        System.out.println("  직원 사이트:   http://localhost:" + web.port() + "/staff/");
        System.out.println("끄려면 Ctrl+C 를 누르세요.");
    }
}
