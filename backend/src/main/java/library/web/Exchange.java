package library.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import library.service.ServiceException;

/** HttpExchange 를 감싸 요청 읽기와 응답 쓰기를 간단하게 한다. */
final class Exchange {
    /** 날짜·시각은 분까지: "2026-12-09T14:00". */
    private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    /** 날짜(LocalDate)는 "2026-12-04", 날짜·시각(LocalDateTime)은 "2026-12-04T14:00" 같은 글자로 주고받는다. */
    static final Gson GSON = new GsonBuilder()
            .serializeNulls()
            .registerTypeAdapter(LocalDateTime.class, new TypeAdapter<LocalDateTime>() {
                @Override
                public void write(JsonWriter out, LocalDateTime value) throws IOException {
                    if (value == null) {
                        out.nullValue();
                    } else {
                        out.value(value.format(MINUTES));
                    }
                }

                @Override
                public LocalDateTime read(JsonReader in) throws IOException {
                    if (in.peek() == JsonToken.NULL) {
                        in.nextNull();
                        return null;
                    }
                    try {
                        return LocalDateTime.parse(in.nextString());
                    } catch (DateTimeParseException e) {
                        throw new JsonParseException("시각 형식 오류", e);
                    }
                }
            })
            .registerTypeAdapter(LocalDate.class, new TypeAdapter<LocalDate>() {
                @Override
                public void write(JsonWriter out, LocalDate value) throws IOException {
                    if (value == null) {
                        out.nullValue();
                    } else {
                        out.value(value.toString());
                    }
                }

                @Override
                public LocalDate read(JsonReader in) throws IOException {
                    if (in.peek() == JsonToken.NULL) {
                        in.nextNull();
                        return null;
                    }
                    try {
                        return LocalDate.parse(in.nextString());
                    } catch (DateTimeParseException e) {
                        throw new JsonParseException("날짜 형식 오류", e);
                    }
                }
            })
            .create();
    private static final int MAX_BODY = 64 * 1024;

    private final HttpExchange ex;
    private Map<String, String> query;

    Exchange(HttpExchange ex) {
        this.ex = ex;
    }

    String method() {
        return ex.getRequestMethod();
    }

    String header(String name) {
        return ex.getRequestHeaders().getFirst(name);
    }

    /** 요청에 실린 쿠키 값. 없으면 null. */
    String cookie(String name) {
        for (String line : ex.getRequestHeaders().getOrDefault("Cookie", java.util.List.of())) {
            for (String part : line.split(";")) {
                int eq = part.indexOf('=');
                if (eq > 0 && part.substring(0, eq).strip().equals(name)) {
                    return part.substring(eq + 1).strip();
                }
            }
        }
        return null;
    }

    void setCookie(String value) {
        ex.getResponseHeaders().add("Set-Cookie", value);
    }

    /** 디코딩된 경로. 예: /api/user/books */
    String path() {
        return ex.getRequestURI().getPath();
    }

    /** 쿼리 문자열의 값. 없거나 비어 있으면 null. */
    String param(String name) {
        if (query == null) {
            query = parseQuery(ex.getRequestURI().getRawQuery());
        }
        String v = query.get(name);
        return v == null || v.isBlank() ? null : v.strip();
    }

    Integer intParam(String name) {
        String v = param(name);
        if (v == null) {
            return null;
        }
        try {
            return Integer.valueOf(v);
        } catch (NumberFormatException e) {
            throw ServiceException.invalid(name + " 값은 숫자여야 합니다: " + v);
        }
    }

    /** "2026-12-09" 형식 날짜. 없으면 null. */
    LocalDate dateParam(String name) {
        String v = param(name);
        if (v == null) {
            return null;
        }
        try {
            return LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            throw ServiceException.invalid(name + " 날짜 형식 오류: " + v);
        }
    }

    /** "2026-12-09T14:00" 형식 시각. 없으면 null. */
    LocalDateTime dateTimeParam(String name) {
        String v = param(name);
        if (v == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(v);
        } catch (DateTimeParseException e) {
            throw ServiceException.invalid(name + " 시각 형식 오류: " + v);
        }
    }

    /** 요청 본문 JSON 을 type 으로 읽는다. 비었거나 형식이 틀리면 INVALID_INPUT. */
    <T> T body(Class<T> type) throws IOException {
        byte[] bytes;
        try (InputStream in = ex.getRequestBody()) {
            bytes = in.readNBytes(MAX_BODY + 1);
        }
        if (bytes.length > MAX_BODY) {
            throw ServiceException.invalid("요청이 너무 큽니다.");
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        T value;
        try {
            value = GSON.fromJson(text, type);
        } catch (JsonParseException | IllegalArgumentException e) {
            throw ServiceException.invalid("요청 형식이 올바르지 않습니다. 입력값을 확인해 주세요.");
        }
        if (value == null) {
            throw ServiceException.invalid("요청 내용이 비어 있습니다.");
        }
        return value;
    }

    void sendJson(int status, Object body) throws IOException {
        send(status, "application/json; charset=utf-8", GSON.toJson(body).getBytes(StandardCharsets.UTF_8));
    }

    void send(int status, String contentType, byte[] bytes) throws IOException {
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        boolean head = "HEAD".equals(method());
        ex.sendResponseHeaders(status, head ? -1 : (bytes.length == 0 ? -1 : bytes.length));
        if (!head && bytes.length > 0) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(bytes);
            }
        }
        ex.close();
    }

    void redirect(int status, String location) throws IOException {
        ex.getResponseHeaders().set("Location", location);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, -1);
        ex.close();
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            try {
                out.putIfAbsent(URLDecoder.decode(key, StandardCharsets.UTF_8),
                        URLDecoder.decode(value, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException e) {
                throw ServiceException.invalid("주소의 검색 조건 형식이 올바르지 않습니다.");
            }
        }
        return out;
    }
}
