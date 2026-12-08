package library.web;

import java.util.Map;
import library.model.Identity;
import library.service.AuthService;

/** 로그인, 로그아웃, 내 정보 (/api/auth/...). */
final class AuthApi extends ApiHandler {

    private record LoginRequest(String id) {
    }

    AuthApi(AuthService auth, Sessions sessions) {
        super("/api/auth", sessions, null);
        route("POST", "/login", r -> {
            Identity who = auth.identify(r.x().body(LoginRequest.class).id());
            sessions.remove(r.sessionToken());
            r.x().setCookie(Sessions.cookieFor(sessions.create(who)));
            return Reply.ok(who);
        });
        route("POST", "/logout", r -> {
            sessions.remove(r.sessionToken());
            r.x().setCookie(Sessions.expiredCookie());
            return Reply.ok(Map.of("loggedOut", true));
        });
        route("GET", "/me", r -> Reply.ok(r.who()));
    }
}
