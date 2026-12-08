package library.service;

import java.util.Optional;
import library.dao.EmployeeDao;
import library.dao.MemberDao;
import library.db.Database;
import library.model.Employee;
import library.model.Identity;
import library.model.Member;
import library.model.Role;

/**
 * 입력한 ID 가 직원인지 회원인지 데이터베이스에서 판별한다.
 * 숫자 ID 는 직원(employees)을 먼저 찾고, 없으면 회원(members)을 찾는다.
 */
public final class AuthService {
    private final EmployeeDao employees;
    private final MemberDao members;

    public AuthService(Database db) {
        this.employees = new EmployeeDao(db);
        this.members = new MemberDao(db);
    }

    public Identity identify(String rawId) {
        String id = rawId == null ? "" : rawId.strip();
        if (id.isEmpty()) {
            throw ServiceException.invalid("ID를 입력해 주세요.");
        }
        if (id.matches("\\d{1,9}")) {
            Optional<Employee> employee = employees.findById(Integer.parseInt(id));
            if (employee.isPresent()) {
                Employee e = employee.get();
                return new Identity(Role.STAFF, String.valueOf(e.employeeId()), e.employeeName(), e.departmentName(),
                        employees.hasHrAccess(e.employeeId()));
            }
        }
        Optional<Member> member = members.findById(id);
        if (member.isPresent()) {
            Member m = member.get();
            return new Identity(Role.MEMBER, m.memberId(), m.memberName(), null, false);
        }
        throw new ServiceException(ServiceException.Kind.UNAUTHORIZED, "UNKNOWN_ID",
                "미등록 ID입니다.");
    }
}
