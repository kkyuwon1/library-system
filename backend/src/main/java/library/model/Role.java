package library.model;

/** 로그인한 사람의 권한. 직원은 이용자 사이트와 직원 사이트를 모두 쓴다. */
public enum Role {
    MEMBER("회원"),
    STAFF("직원");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
