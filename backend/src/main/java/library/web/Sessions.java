package library.web;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import library.model.Identity;

/**
 * 로그인 세션. 자바 메모리에만 있으므로 서버를 끄면 모두 로그아웃된다.
 * 세션 값은 추측할 수 없는 임의의 문자열이고, 브라우저에는 이 값만 쿠키로 간다.
 */
final class Sessions {
    static final String COOKIE = "lib_session";
    private static final Duration IDLE_LIMIT = Duration.ofHours(8);

    private record Entry(Identity who, Instant lastSeen) {
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    String create(Identity who) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        entries.put(token, new Entry(who, Instant.now()));
        return token;
    }

    /** 살아 있는 세션의 주인. 찾으면 마지막 사용 시각을 갱신한다. */
    Optional<Identity> find(String token) {
        if (token == null) {
            return Optional.empty();
        }
        Entry entry = entries.get(token);
        if (entry == null) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        if (entry.lastSeen().plus(IDLE_LIMIT).isBefore(now)) {
            entries.remove(token);
            return Optional.empty();
        }
        entries.put(token, new Entry(entry.who(), now));
        return Optional.of(entry.who());
    }

    void remove(String token) {
        if (token != null) {
            entries.remove(token);
        }
    }

    static String cookieFor(String token) {
        return COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Strict";
    }

    static String expiredCookie() {
        return COOKIE + "=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict";
    }
}
