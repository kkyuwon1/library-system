package library.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import library.model.Identity;
import library.model.Role;
import library.service.ServiceException;

/**
 * API 공통 처리. 하위 클래스는 생성자에서 route(...) 로 주소를 등록한다.
 * 로그인·권한 확인과 예외 → HTTP 상태 코드·{"error": {code, message}} 변환을 여기서 한다.
 */
class ApiHandler implements HttpHandler {

    @FunctionalInterface
    interface Action {
        Reply handle(Request r) throws IOException;
    }

    /** 처리 함수가 받는 것: 요청과, 로그인했다면 그 사람. */
    record Request(Exchange x, Identity who, String sessionToken) {
    }

    record Reply(int status, Object body) {
        static Reply ok(Object body) {
            return new Reply(200, body);
        }

        static Reply created(Object body) {
            return new Reply(201, body);
        }
    }

    private record ErrorBody(Error error) {
    }

    private record Error(String code, String message) {
    }

    private final String prefix;
    private final Sessions sessions;
    private final Role requiredRole;
    /** 경로 → (메서드 → 처리) */
    private final Map<String, Map<String, Action>> routes = new LinkedHashMap<>();

    /**
     * @param prefix       예: "/api/user". 등록한 경로는 prefix 뒤에 붙는다.
     * @param requiredRole 이 API 전체에 필요한 권한. null 이면 누구나.
     */
    ApiHandler(String prefix, Sessions sessions, Role requiredRole) {
        this.prefix = prefix;
        this.sessions = sessions;
        this.requiredRole = requiredRole;
    }

    final void route(String method, String path, Action action) {
        routes.computeIfAbsent(path, p -> new LinkedHashMap<>()).put(method, action);
    }

    @Override
    public final void handle(HttpExchange raw) throws IOException {
        Exchange x = new Exchange(raw);
        try {
            if (!"GET".equals(x.method()) && !sameOrigin(x)) {
                throw new ServiceException(ServiceException.Kind.FORBIDDEN, "BAD_ORIGIN",
                        "다른 사이트에서 보낸 요청은 처리하지 않습니다.");
            }
            String token = x.cookie(Sessions.COOKIE);
            Identity who = sessions.find(token).orElse(null);
            checkRole(who);

            String path = x.path();
            String sub = path.startsWith(prefix) ? path.substring(prefix.length()) : null;
            Map<String, Action> byMethod = sub == null ? null : routes.get(sub);
            if (byMethod == null) {
                sendError(x, 404, "NOT_FOUND", "없는 주소입니다: " + path);
                return;
            }
            Action action = byMethod.get(x.method());
            if (action == null) {
                sendError(x, 405, "METHOD_NOT_ALLOWED", x.method() + " 요청은 이 주소에서 쓸 수 없습니다.");
                return;
            }
            Reply reply = action.handle(new Request(x, who, token));
            x.sendJson(reply.status(), reply.body());
        } catch (ServiceException e) {
            sendError(x, statusOf(e.kind()), e.code(), e.getMessage());
        } catch (Exception e) {
            System.err.println("[오류] " + x.method() + " " + x.path());
            e.printStackTrace();
            sendError(x, 500, "INTERNAL", "처리 중 문제가 생겼습니다. 잠시 후 다시 시도해 주세요.");
        }
    }

    private void checkRole(Identity who) {
        if (requiredRole == null) {
            return;
        }
        if (who == null) {
            throw new ServiceException(ServiceException.Kind.UNAUTHORIZED, "LOGIN_REQUIRED", "로그인이 필요합니다.");
        }
        if (requiredRole == Role.STAFF && !who.isStaff()) {
            throw new ServiceException(ServiceException.Kind.FORBIDDEN, "STAFF_ONLY", "직원만 쓸 수 있는 기능입니다.");
        }
    }

    /** 브라우저가 보낸 Origin 이 있으면 이 서버 주소와 같아야 한다. */
    private static boolean sameOrigin(Exchange x) {
        String origin = x.header("Origin");
        return origin == null || origin.equals("http://" + x.header("Host"));
    }

    private static int statusOf(ServiceException.Kind kind) {
        return switch (kind) {
            case INVALID_INPUT -> 400;
            case UNAUTHORIZED -> 401;
            case FORBIDDEN -> 403;
            case NOT_FOUND -> 404;
            case RULE_VIOLATION -> 409;
        };
    }

    private static void sendError(Exchange x, int status, String code, String message) throws IOException {
        x.sendJson(status, new ErrorBody(new Error(code, message)));
    }
}
