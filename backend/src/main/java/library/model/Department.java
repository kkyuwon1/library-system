package library.model;

/** 부서. hrAccess: 인사 관리 권한, headcount: 소속 직원 수. */
public record Department(int departmentId, String name, String location, boolean hrAccess, int headcount) {
}
