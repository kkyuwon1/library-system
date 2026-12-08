package library.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import library.model.Identity;

/**
 * web/ 폴더의 파일을 내려준다.
 * /staff/... → web/staff, /common/... → web/common, 나머지 → web/user.
 * 각 폴더 밖의 파일은 절대 내려주지 않는다.
 */
final class StaticFiles implements HttpHandler {
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8",
            "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8",
            "json", "application/json; charset=utf-8",
            "svg", "image/svg+xml",
            "png", "image/png",
            "ico", "image/x-icon");

    private static final String LOGIN_FOR_STAFF = "/login.html?next=%2Fstaff%2F";

    private final Path root;
    private final Sessions sessions;

    StaticFiles(Path webRoot, Sessions sessions) {
        this.root = webRoot.toAbsolutePath().normalize();
        this.sessions = sessions;
    }

    @Override
    public void handle(HttpExchange raw) throws IOException {
        Exchange x = new Exchange(raw);
        if (!"GET".equals(x.method()) && !"HEAD".equals(x.method())) {
            x.send(405, "text/plain; charset=utf-8", "허용되지 않는 요청입니다.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String path = x.path();
        if (path.equals("/staff")) {
            x.redirect(301, "/staff/");
            return;
        }
        if (path.startsWith("/staff/")) {
            // 직원 사이트 파일은 직원으로 로그인한 사람에게만 내려준다.
            Identity who = sessions.find(x.cookie(Sessions.COOKIE)).orElse(null);
            if (who == null) {
                x.redirect(302, LOGIN_FOR_STAFF);
                return;
            }
            if (!who.isStaff()) {
                x.redirect(302, LOGIN_FOR_STAFF + "&reason=forbidden");
                return;
            }
        }
        Path file = resolve(path);
        if (file == null) {
            x.send(404, "text/plain; charset=utf-8", "페이지를 찾을 수 없습니다.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        x.send(200, typeOf(file), Files.readAllBytes(file));
    }

    /** 요청 경로에 해당하는 파일. 없거나 허용 폴더 밖이면 null. */
    private Path resolve(String path) {
        Path base;
        String rest;
        if (path.startsWith("/staff/")) {
            base = root.resolve("staff");
            rest = path.substring("/staff/".length());
        } else if (path.startsWith("/common/")) {
            base = root.resolve("common");
            rest = path.substring("/common/".length());
        } else {
            base = root.resolve("user");
            rest = path.startsWith("/") ? path.substring(1) : path;
        }
        try {
            Path file = base.resolve(rest).normalize();
            if (!file.startsWith(base)) {
                return null;
            }
            if (Files.isDirectory(file)) {
                file = file.resolve("index.html");
            }
            return Files.isRegularFile(file) ? file : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static String typeOf(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return TYPES.getOrDefault(ext, "application/octet-stream");
    }
}
