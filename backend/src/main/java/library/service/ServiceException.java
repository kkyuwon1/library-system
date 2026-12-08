package library.service;

/**
 * 사용자가 고칠 수 있는 문제(입력 오류, 규칙 위반 등).
 * 메시지는 화면에 그대로 보여 주므로 한국어로, 사용자가 알아들을 수 있게 쓴다.
 */
public class ServiceException extends RuntimeException {
    /** 문제의 종류. 웹 연결부가 HTTP 상태 코드를 고를 때 쓴다. */
    public enum Kind {
        INVALID_INPUT,
        UNAUTHORIZED,
        FORBIDDEN,
        NOT_FOUND,
        RULE_VIOLATION
    }

    private final Kind kind;
    private final String code;

    public ServiceException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public static ServiceException invalid(String message) {
        return new ServiceException(Kind.INVALID_INPUT, "INVALID_INPUT", message);
    }

    public Kind kind() {
        return kind;
    }

    public String code() {
        return code;
    }
}
