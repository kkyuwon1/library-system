package library.model;

/**
 * 로그인한 사람. 회원이면 id 는 회원ID, 직원이면 직원 번호. department 는 직원의 부서 이름(없으면 null).
 * hr: 로그인할 때 인사 권한 부서였는지(메뉴 표시용). 인사 API 는 요청마다 DB 에서 다시 확인한다.
 */
public record Identity(Role role, String id, String name, String department, boolean hr) {

    public boolean isStaff() {
        return role == Role.STAFF;
    }
}
