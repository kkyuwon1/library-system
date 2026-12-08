package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import library.TestDatabase;
import library.model.Identity;
import library.model.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthServiceTest {
    private AuthService auth;

    @BeforeEach
    void setUp() {
        auth = new AuthService(TestDatabase.fresh());
    }

    @Test
    void employeeNumberMeansStaff() {
        Identity who = auth.identify("9001");
        assertEquals(Role.STAFF, who.role());
        assertEquals("9001", who.id());
        assertEquals("직원일", who.name());
        assertEquals("열람봉사과", who.department());
    }

    @Test
    void employeeWithoutDepartment() {
        Identity who = auth.identify("9002");
        assertEquals(Role.STAFF, who.role());
        assertNull(who.department());
    }

    @Test
    void memberIdMeansMember() {
        Identity who = auth.identify(" m001 ");
        assertEquals(Role.MEMBER, who.role());
        assertEquals("M001", who.id());
        assertEquals("홍길동", who.name());
        assertNull(who.department());
    }

    @Test
    void unknownIdIsRejected() {
        ServiceException e = assertThrows(ServiceException.class, () -> auth.identify("NOPE"));
        assertEquals(ServiceException.Kind.UNAUTHORIZED, e.kind());
        assertEquals("UNKNOWN_ID", e.code());
        assertEquals("UNKNOWN_ID", assertThrows(ServiceException.class, () -> auth.identify("99999")).code());
        assertEquals("UNKNOWN_ID", assertThrows(ServiceException.class, () -> auth.identify("99999999999")).code());
    }

    @Test
    void blankIdIsInvalid() {
        assertEquals("INVALID_INPUT", assertThrows(ServiceException.class, () -> auth.identify("  ")).code());
        assertEquals("INVALID_INPUT", assertThrows(ServiceException.class, () -> auth.identify(null)).code());
    }
}
