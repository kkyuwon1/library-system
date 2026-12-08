# 0단계: 정리와 기반 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 기존 콘솔 프로그램 3개(검색, 신규 등록, 반납)를 설정 파일과 DAO 구조로 옮기고, 새 데이터베이스 `library_system`을 스크립트로 만들 수 있게 한다.

**Architecture:** 접속 정보는 `db.properties`에서 읽고(`DbConfig`), 연결은 `Database` 한 곳에서 만든다. SQL은 `library.dao`에만 두고 모두 `PreparedStatement`를 쓴다. `SetupDb`가 `sql/`의 스크립트를 순서대로 적용해 데이터베이스를 만든다.

**Tech Stack:** Java 22(대상 17), Maven 3.9.16, MySQL 8.0, MySQL Connector/J 9.7.0, JUnit 6.1.3

설계 문서: `docs/superpowers/specs/2026-12-04-library-system-design.md`

**상태: 완료 (2026-12-04).** 전체 테스트 40개 통과, 콘솔에서 검색·등록·반납 확인.

계획과 달라진 점
- `DbConfig`에 `toString()`을 추가해 비밀번호가 로그에 찍히지 않게 했다.
- `LegacyDbReport`는 대상 데이터베이스가 없으면 서버에 있는 데이터베이스 목록을 보여 준다.
- Task 5 결과: 이 PC의 MySQL에 `librarydb`가 없었다. 계획대로 새 샘플 데이터로 진행했다.
- 테스트 클래스를 여러 개 지정할 때는 쉼표로 구분한다. 예: `mvn -B test "-Dtest=DbConfigTest,SqlSplitterTest"`

---

## 미리 알아둘 것

- 모든 명령은 `library-system/backend` 폴더에서 PowerShell로 실행한다.
- DB를 쓰는 테스트는 `library_system_test` 데이터베이스에서 실행된다. `db.properties`에 비밀번호가 없으면 건너뛴다.
- 수업 때 만든 `librarydb`는 읽기만 한다. `SchemaInstaller`는 이 이름을 거부한다.
- 이 폴더는 아직 git 저장소가 아니므로 커밋 단계는 넣지 않았다.

## 파일 구성

| 파일 | 역할 |
|---|---|
| `backend/src/main/java/library/db/ConfigException.java` | 설정 파일 문제를 알리는 예외 |
| `backend/src/main/java/library/db/DbConfig.java` | `db.properties` 읽기, 접속 주소 만들기 |
| `backend/src/main/java/library/db/SqlSplitter.java` | SQL 스크립트를 문장 단위로 나누기 |
| `backend/src/main/java/library/db/DataAccessException.java` | DB 작업 실패를 알리는 예외 |
| `backend/src/main/java/library/db/Database.java` | DB 연결 만들기 |
| `backend/src/main/java/library/db/SchemaInstaller.java` | 데이터베이스 생성, 삭제, 스크립트 적용 |
| `backend/src/main/java/library/model/BookStatus.java` | 도서 상태 4종 |
| `backend/src/main/java/library/model/Book.java` | 조회한 도서 한 권 |
| `backend/src/main/java/library/model/NewBook.java` | 등록할 도서 입력값 |
| `backend/src/main/java/library/dao/BookDao.java` | 도서 검색, 단건 조회, 등록 |
| `backend/src/main/java/library/dao/LoanDao.java` | 반납 |
| `backend/src/main/java/library/tools/SetupDb.java` | 데이터베이스 설치 프로그램 |
| `backend/src/main/java/library/tools/LegacyDbReport.java` | 기존 `librarydb` 점검 프로그램 |
| `backend/src/main/java/library/tools/ConsoleApp.java` | 검색·등록·반납 콘솔 메뉴 |
| `backend/src/test/java/library/TestDatabase.java` | 테스트용 DB 준비 |
| `backend/src/test/resources/fixture.sql` | 테스트용 고정 데이터 |
| `sql/02_improvements.sql` | 스키마 보완 (0단계: ISBN) |
| `sql/04_seed.sql` | 샘플 데이터 |

---

### Task 1: 설정 파일 읽기 (`DbConfig`)

**Files:**
- Create: `backend/src/main/java/library/db/ConfigException.java`
- Create: `backend/src/main/java/library/db/DbConfig.java`
- Test: `backend/src/test/java/library/db/DbConfigTest.java`

- [x] **Step 1: 실패하는 테스트 작성**

`backend/src/test/java/library/db/DbConfigTest.java`

```java
package library.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DbConfigTest {
    @TempDir
    Path dir;

    private Path write(String text) throws IOException {
        Path file = dir.resolve("db.properties");
        Files.writeString(file, text);
        return file;
    }

    private static final String FULL = """
            db.host=localhost
            db.port=3306
            db.name=library_system
            db.user=root
            db.password=secret
            """;

    @Test
    void loadsAllValues() throws IOException {
        DbConfig c = DbConfig.load(write(FULL));
        assertEquals("localhost", c.host());
        assertEquals(3306, c.port());
        assertEquals("library_system", c.name());
        assertEquals("root", c.user());
        assertEquals("secret", c.password());
        assertTrue(c.hasPassword());
    }

    @Test
    void emptyPasswordLoadsButIsReported() throws IOException {
        DbConfig c = DbConfig.load(write(FULL.replace("db.password=secret", "db.password=")));
        assertEquals("", c.password());
        assertFalse(c.hasPassword());
    }

    @Test
    void missingFileExplainsWhatToDo() {
        ConfigException e = assertThrows(ConfigException.class,
                () -> DbConfig.load(dir.resolve("nope.properties")));
        assertTrue(e.getMessage().contains("db.properties.example"), e.getMessage());
    }

    @Test
    void missingKeyIsNamed() throws IOException {
        Path file = write(FULL.replace("db.name=library_system\n", ""));
        ConfigException e = assertThrows(ConfigException.class, () -> DbConfig.load(file));
        assertTrue(e.getMessage().contains("db.name"), e.getMessage());
    }

    @Test
    void portMustBeANumber() throws IOException {
        Path file = write(FULL.replace("db.port=3306", "db.port=abc"));
        ConfigException e = assertThrows(ConfigException.class, () -> DbConfig.load(file));
        assertTrue(e.getMessage().contains("db.port"), e.getMessage());
    }

    @Test
    void rejectsDatabaseNameWithUnsafeCharacters() throws IOException {
        Path file = write(FULL.replace("db.name=library_system", "db.name=lib`; DROP DATABASE x"));
        ConfigException e = assertThrows(ConfigException.class, () -> DbConfig.load(file));
        assertTrue(e.getMessage().contains("db.name"), e.getMessage());
    }

    @Test
    void buildsJdbcUrls() throws IOException {
        DbConfig c = DbConfig.load(write(FULL));
        assertEquals("jdbc:mysql://localhost:3306/library_system?characterEncoding=UTF-8", c.jdbcUrl());
        assertEquals("jdbc:mysql://localhost:3306/?characterEncoding=UTF-8", c.serverUrl());
    }

    @Test
    void testConfigUsesSeparateDatabase() throws IOException {
        DbConfig c = DbConfig.load(write(FULL));
        assertEquals("library_system_test", c.forTest().name());
        assertEquals("library_system", c.name());
    }
}
```

- [x] **Step 2: 실패 확인**

Run: `mvn -B test "-Dtest=DbConfigTest"`
Expected: 컴파일 오류. `cannot find symbol ... class DbConfig`

- [x] **Step 3: 구현**

`backend/src/main/java/library/db/ConfigException.java`

```java
package library.db;

/** db.properties 가 없거나 내용이 잘못되었을 때. 메시지는 사용자에게 그대로 보여 준다. */
public class ConfigException extends RuntimeException {
    public ConfigException(String message) {
        super(message);
    }
}
```

`backend/src/main/java/library/db/DbConfig.java`

```java
package library.db;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** db.properties 에서 읽은 MySQL 접속 정보. */
public record DbConfig(String host, int port, String name, String user, String password) {

    private static final String OPTIONS = "?characterEncoding=UTF-8";

    public DbConfig {
        // 데이터베이스 이름은 CREATE DATABASE 문에 그대로 들어가므로 안전한 글자만 허용한다.
        if (!name.matches("[A-Za-z0-9_]+")) {
            throw new ConfigException("db.name 은 영문, 숫자, 밑줄(_)만 쓸 수 있습니다: " + name);
        }
    }

    public static DbConfig load(Path file) {
        if (!Files.exists(file)) {
            throw new ConfigException(file.toAbsolutePath() + " 파일이 없습니다. "
                    + "db.properties.example 을 db.properties 로 복사한 뒤 값을 채워 주세요.");
        }
        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(in);
        } catch (IOException e) {
            throw new ConfigException(file + " 파일을 읽지 못했습니다: " + e.getMessage());
        }
        String portText = required(p, "db.port");
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            throw new ConfigException("db.port 는 숫자여야 합니다: " + portText);
        }
        return new DbConfig(required(p, "db.host"), port, required(p, "db.name"),
                required(p, "db.user"), p.getProperty("db.password", "").trim());
    }

    private static String required(Properties p, String key) {
        String value = p.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new ConfigException("db.properties 에 " + key + " 값이 없습니다.");
        }
        return value.trim();
    }

    public boolean hasPassword() {
        return !password.isEmpty();
    }

    /** 이 시스템의 데이터베이스에 접속하는 주소. */
    public String jdbcUrl() {
        return "jdbc:mysql://" + host + ":" + port + "/" + name + OPTIONS;
    }

    /** 데이터베이스를 지정하지 않은 주소. 데이터베이스를 만들거나 지울 때 쓴다. */
    public String serverUrl() {
        return "jdbc:mysql://" + host + ":" + port + "/" + OPTIONS;
    }

    public DbConfig withName(String newName) {
        return new DbConfig(host, port, newName, user, password);
    }

    /** 자동 테스트가 쓰는 별도 데이터베이스. */
    public DbConfig forTest() {
        return withName(name + "_test");
    }
}
```

- [x] **Step 4: 통과 확인**

Run: `mvn -B test "-Dtest=DbConfigTest"`
Expected: `Tests run: 8, Failures: 0, Errors: 0, Skipped: 0`

---

### Task 2: SQL 스크립트 나누기 (`SqlSplitter`)

mysqldump 파일에는 `/*!40101 ... */;` 같은 실행 주석과 `--` 주석이 섞여 있다. JDBC는 한 번에 문장 하나만 실행하므로 직접 나눈다.

**Files:**
- Create: `backend/src/main/java/library/db/SqlSplitter.java`
- Test: `backend/src/test/java/library/db/SqlSplitterTest.java`

- [x] **Step 1: 실패하는 테스트 작성**

`backend/src/test/java/library/db/SqlSplitterTest.java`

```java
package library.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class SqlSplitterTest {

    @Test
    void splitsOnSemicolons() {
        assertEquals(List.of("SELECT 1", "SELECT 2"), SqlSplitter.split("SELECT 1;\nSELECT 2;\n"));
    }

    @Test
    void lastStatementNeedsNoSemicolon() {
        assertEquals(List.of("SELECT 1", "SELECT 2"), SqlSplitter.split("SELECT 1; SELECT 2"));
    }

    @Test
    void keepsSemicolonInsideQuotes() {
        assertEquals(List.of("INSERT INTO t VALUES ('a;b', \"c;d\")", "SELECT `x;y` FROM t"),
                SqlSplitter.split("INSERT INTO t VALUES ('a;b', \"c;d\"); SELECT `x;y` FROM t;"));
    }

    @Test
    void handlesDoubledAndEscapedQuotes() {
        assertEquals(List.of("SELECT 'it''s; ok'", "SELECT 'a\\'; b'"),
                SqlSplitter.split("SELECT 'it''s; ok'; SELECT 'a\\'; b';"));
    }

    @Test
    void dropsLineComments() {
        assertEquals(List.of("SELECT 1"),
                SqlSplitter.split("-- 설명; 주석\nSELECT 1; # 끝; 주석\n-- 마지막 줄"));
    }

    @Test
    void doubleDashWithoutSpaceIsNotAComment() {
        assertEquals(List.of("SELECT 5--3"), SqlSplitter.split("SELECT 5--3;"));
    }

    @Test
    void dropsBlockCommentsButKeepsExecutableOnes() {
        assertEquals(List.of("SELECT 1", "/*!40101 SET NAMES utf8 */"),
                SqlSplitter.split("/* 주석; */ SELECT 1; /*!40101 SET NAMES utf8 */;"));
    }

    @Test
    void ignoresEmptyStatements() {
        assertEquals(List.of(), SqlSplitter.split(";;\n ; \n-- 주석만\n"));
    }

    @Test
    void originalSchemaHas31CreateTables() throws IOException {
        String schema = Files.readString(Path.of("..", "sql", "01_schema.sql"));
        long creates = SqlSplitter.split(schema).stream().filter(s -> s.startsWith("CREATE TABLE")).count();
        assertEquals(31, creates);
    }
}
```

- [x] **Step 2: 실패 확인**

Run: `mvn -B test "-Dtest=SqlSplitterTest"`
Expected: 컴파일 오류. `cannot find symbol ... SqlSplitter`

- [x] **Step 3: 구현**

`backend/src/main/java/library/db/SqlSplitter.java`

```java
package library.db;

import java.util.ArrayList;
import java.util.List;

/**
 * SQL 스크립트를 문장 단위로 나눈다.
 * 따옴표 안의 세미콜론은 구분자로 보지 않고, 주석은 버린다.
 * 단, MySQL 이 실제로 실행하는 주석은 남긴다 (느낌표로 시작하는 블록 주석).
 */
public final class SqlSplitter {
    private SqlSplitter() {
    }

    public static List<String> split(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int n = script.length();
        int i = 0;
        while (i < n) {
            char c = script.charAt(i);
            char next = i + 1 < n ? script.charAt(i + 1) : '\0';
            if (c == '\'' || c == '"' || c == '`') {
                int end = closingQuote(script, i);
                current.append(script, i, end + 1);
                i = end + 1;
            } else if (c == '-' && next == '-' && (i + 2 >= n || Character.isWhitespace(script.charAt(i + 2)))) {
                i = lineEnd(script, i);
            } else if (c == '#') {
                i = lineEnd(script, i);
            } else if (c == '/' && next == '*') {
                int close = script.indexOf("*/", i + 2);
                int end = close < 0 ? n : close + 2;
                boolean executable = i + 2 < n && script.charAt(i + 2) == '!';
                if (executable) {
                    current.append(script, i, end);
                }
                i = end;
            } else if (c == ';') {
                flush(statements, current);
                i++;
            } else {
                current.append(c);
                i++;
            }
        }
        flush(statements, current);
        return statements;
    }

    private static void flush(List<String> statements, StringBuilder current) {
        String statement = current.toString().trim();
        if (!statement.isEmpty()) {
            statements.add(statement);
        }
        current.setLength(0);
    }

    /** start 위치의 따옴표와 짝이 되는 닫는 따옴표의 위치. 닫히지 않으면 마지막 글자. */
    private static int closingQuote(String s, int start) {
        char quote = s.charAt(start);
        int i = start + 1;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\' && quote != '`') {
                i += 2;
            } else if (c == quote && i + 1 < s.length() && s.charAt(i + 1) == quote) {
                i += 2;
            } else if (c == quote) {
                return i;
            } else {
                i++;
            }
        }
        return s.length() - 1;
    }

    /** from 이 있는 줄의 끝(줄바꿈 문자 위치). 줄바꿈은 남겨 두어 앞뒤 단어가 붙지 않게 한다. */
    private static int lineEnd(String s, int from) {
        int newline = s.indexOf('\n', from);
        return newline < 0 ? s.length() : newline;
    }
}
```

- [x] **Step 4: 통과 확인**

Run: `mvn -B test "-Dtest=SqlSplitterTest"`
Expected: `Tests run: 9, Failures: 0, Errors: 0, Skipped: 0`

---

### Task 3: 스키마 보완, 테스트 데이터, 샘플 데이터 (SQL)

**Files:**
- Create: `sql/02_improvements.sql`
- Create: `backend/src/test/resources/fixture.sql`
- Create: `sql/04_seed.sql`

- [x] **Step 1: `sql/02_improvements.sql` 작성**

```sql
-- 스키마 보완.
-- 제출 당시 스키마(01_schema.sql)는 그대로 두고, 고칠 점은 이 파일에서 고친다.

-- [0단계] ISBN: int 의 최댓값은 2,147,483,647 이라 13자리 ISBN 이 들어가지 않는다.
ALTER TABLE books MODIFY COLUMN ISBN varchar(13) DEFAULT NULL;
```

- [x] **Step 2: `backend/src/test/resources/fixture.sql` 작성**

테스트가 기대하는 값이 이 파일에 고정되어 있다. 샘플 데이터(`04_seed.sql`)를 바꿔도 테스트는 영향받지 않는다.

```sql
-- 자동 테스트용 고정 데이터. 테스트가 이 값들을 그대로 기대하므로 바꿀 때는 테스트도 함께 본다.

INSERT INTO bookgenres (GenreID, GenreName) VALUES
  (1, '소설'), (2, '과학'), (3, '역사');

INSERT INTO books (BookID, ISBN, Title, Author, Publisher, StorageRoom, GenreID) VALUES
  ('T001', '9790000000011', '데이터베이스 개론', '김데이터', '한빛', '제1자료실', 2),
  ('T002', '9790000000028', '데이터 과학 입문', '이분석', '길벗', '제1자료실', 2),
  ('T003', '9790000000035', '조선의 역사', '박역사', '창비', '제2자료실', 3),
  ('T004', '9790000000042', '바다의 소설', '최바다', '문학동네', '제2자료실', 1),
  ('T005', '9790000000059', '100% 활용법', '정활용', '한빛', '제1자료실', NULL),
  ('T006', '9790000000066', 'It''s SQL', 'O''Neil', 'Pearson', '제3자료실', 2);

INSERT INTO members (MemberID, MemberName, PhoneNumber) VALUES
  ('M001', '홍길동', '010-0000-0001'),
  ('M002', '김영희', '010-0000-0002');

-- T002 는 대출 중, T003 은 대출 불가, T004 는 분실. 나머지는 대출 가능.
INSERT INTO borrowedbooks (BookID, BorrowDate, DueDate, MemberID) VALUES
  ('T002', '2026-11-20', '2026-12-04', 'M001');

INSERT INTO unborrowablebooks (BookID, Reason) VALUES ('T003', '훼손');

INSERT INTO lostbooks (BookID, LostDate) VALUES ('T004', '2026-10-01');
```

- [x] **Step 3: `sql/04_seed.sql` 작성**

실행한 날을 기준으로 날짜가 정해지도록 `CURDATE()`를 쓴다. ISBN은 실제 값이 아닌 샘플 값이다.

```sql
-- 샘플 데이터. 화면을 확인하기 위한 것으로, ISBN 과 전화번호는 실제 값이 아니다.
-- 단계가 진행되면서 다른 테이블의 데이터를 이 파일에 추가한다.

INSERT INTO bookgenres (GenreID, GenreName) VALUES
  (1, '소설'), (2, '과학'), (3, '역사'), (4, '인문'), (5, '컴퓨터'), (6, '에세이'), (7, '아동');

INSERT INTO books (BookID, ISBN, Title, Author, Publisher, StorageRoom, GenreID) VALUES
  ('B0001', '9790000001001', '데미안', '헤르만 헤세', '민음사', '제1자료실', 1),
  ('B0002', '9790000001001', '데미안', '헤르만 헤세', '민음사', '제1자료실', 1),
  ('B0003', '9790000001018', '1984', '조지 오웰', '민음사', '제1자료실', 1),
  ('B0004', '9790000001025', '채식주의자', '한강', '창비', '제1자료실', 1),
  ('B0005', '9790000001032', '소년이 온다', '한강', '창비', '제1자료실', 1),
  ('B0006', '9790000001049', '아몬드', '손원평', '창비', '제1자료실', 1),
  ('B0007', '9790000001056', '나미야 잡화점의 기적', '히가시노 게이고', '현대문학', '제1자료실', 1),
  ('B0008', '9790000002008', '코스모스', '칼 세이건', '사이언스북스', '제2자료실', 2),
  ('B0009', '9790000002015', '이기적 유전자', '리처드 도킨스', '을유문화사', '제2자료실', 2),
  ('B0010', '9790000002022', '거의 모든 것의 역사', '빌 브라이슨', '까치', '제2자료실', 2),
  ('B0011', '9790000003005', '사피엔스', '유발 하라리', '김영사', '제2자료실', 3),
  ('B0012', '9790000003012', '총, 균, 쇠', '재레드 다이아몬드', '김영사', '제2자료실', 3),
  ('B0013', '9790000003029', '역사의 쓸모', '최태성', '다산초당', '제2자료실', 3),
  ('B0014', '9790000004002', '정의란 무엇인가', '마이클 샌델', '와이즈베리', '제2자료실', 4),
  ('B0015', '9790000004019', '미움받을 용기', '기시미 이치로', '인플루엔셜', '제2자료실', 4),
  ('B0016', '9790000005009', 'Clean Code', 'Robert C. Martin', 'Prentice Hall', '제3자료실', 5),
  ('B0017', '9790000005016', 'Database System Concepts', 'Abraham Silberschatz', 'McGraw-Hill', '제3자료실', 5),
  ('B0018', '9790000005023', '이것이 MySQL이다', '우재남', '한빛미디어', '제3자료실', 5),
  ('B0019', '9790000005030', '혼자 공부하는 SQL', '우재남', '한빛미디어', '제3자료실', 5),
  ('B0020', '9790000005047', 'Java의 정석', '남궁성', '도우출판', '제3자료실', 5),
  ('B0021', '9790000006006', '여행의 이유', '김영하', '문학동네', '제1자료실', 6),
  ('B0022', '9790000007003', '어린 왕자', '생텍쥐페리', '열린책들', '어린이자료실', 7),
  ('B0023', '9790000007010', '해리 포터와 마법사의 돌', 'J.K. 롤링', '문학수첩', '어린이자료실', 7),
  ('B0024', '9790000007027', '마당을 나온 암탉', '황선미', '사계절', '어린이자료실', 7);

INSERT INTO members (MemberID, MemberName, PhoneNumber) VALUES
  ('M0001', '김민준', '010-0000-1001'),
  ('M0002', '이서연', '010-0000-1002'),
  ('M0003', '박지호', '010-0000-1003'),
  ('M0004', '최수아', '010-0000-1004'),
  ('M0005', '정도윤', '010-0000-1005'),
  ('M0006', '강하은', '010-0000-1006'),
  ('M0007', '조예준', '010-0000-1007'),
  ('M0008', '윤지우', '010-0000-1008');

-- 대출 중인 책 5권. B0012 는 반납 예정일이 지난 상태.
INSERT INTO borrowedbooks (BookID, BorrowDate, DueDate, MemberID) VALUES
  ('B0001', CURDATE() - INTERVAL 3 DAY,  CURDATE() + INTERVAL 11 DAY, 'M0001'),
  ('B0008', CURDATE() - INTERVAL 10 DAY, CURDATE() + INTERVAL 4 DAY,  'M0001'),
  ('B0016', CURDATE() - INTERVAL 6 DAY,  CURDATE() + INTERVAL 8 DAY,  'M0002'),
  ('B0018', CURDATE() - INTERVAL 13 DAY, CURDATE() + INTERVAL 1 DAY,  'M0003'),
  ('B0012', CURDATE() - INTERVAL 20 DAY, CURDATE() - INTERVAL 6 DAY,  'M0004');

INSERT INTO unborrowablebooks (BookID, Reason) VALUES
  ('B0017', '참고도서 (관내 열람만 가능)'),
  ('B0010', '훼손으로 수선 중');

INSERT INTO lostbooks (BookID, LostDate) VALUES
  ('B0023', CURDATE() - INTERVAL 40 DAY);
```

- [x] **Step 4: 스크립트가 문장으로 잘 나뉘는지 확인**

Task 2의 테스트가 `01_schema.sql`을 확인한다. 나머지 파일은 Task 4의 설치 테스트에서 실제 MySQL로 확인한다.

---

### Task 4: DB 연결과 설치 (`Database`, `SchemaInstaller`, `TestDatabase`)

**Files:**
- Create: `backend/src/main/java/library/db/DataAccessException.java`
- Create: `backend/src/main/java/library/db/Database.java`
- Create: `backend/src/main/java/library/db/SchemaInstaller.java`
- Create: `backend/src/test/java/library/TestDatabase.java`
- Test: `backend/src/test/java/library/db/SchemaInstallerTest.java`

- [x] **Step 1: 테스트 도우미와 실패하는 테스트 작성**

`backend/src/test/java/library/TestDatabase.java`

```java
package library;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import library.db.ConfigException;
import library.db.Database;
import library.db.DbConfig;
import library.db.SchemaInstaller;
import org.junit.jupiter.api.Assumptions;

/** 자동 테스트가 쓰는 데이터베이스(이름 끝이 _test)를 준비한다. 실제 데이터에는 닿지 않는다. */
public final class TestDatabase {
    private static final Path CONFIG = Path.of("db.properties");
    private static final Path SQL_DIR = Path.of("..", "sql");
    private static Database database;

    private TestDatabase() {
    }

    /** db.properties 가 있고 비밀번호가 채워져 있을 때만 DB 테스트를 실행한다. */
    public static boolean available() {
        try {
            return Files.exists(CONFIG) && DbConfig.load(CONFIG).hasPassword();
        } catch (ConfigException e) {
            return false;
        }
    }

    /**
     * 표를 모두 비우고 fixture.sql 을 넣은 테스트 데이터베이스를 돌려준다.
     * 데이터베이스와 표는 테스트 실행당 한 번만 새로 만든다.
     */
    public static synchronized Database fresh() {
        Assumptions.assumeTrue(available(),
                "backend/db.properties 에 비밀번호가 없어 DB 테스트를 건너뜁니다.");
        if (database == null) {
            Database db = new Database(DbConfig.load(CONFIG).forTest());
            SchemaInstaller installer = new SchemaInstaller(db, SQL_DIR);
            installer.drop();
            installer.create();
            installer.applySchema();
            database = db;
        }
        clearAllTables(database);
        new SchemaInstaller(database, SQL_DIR).applySql(readFixture(), "fixture.sql");
        return database;
    }

    private static void clearAllTables(Database db) {
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (ResultSet rs = st.executeQuery("SHOW TABLES")) {
                while (rs.next()) {
                    tables.add(rs.getString(1));
                }
            }
            st.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String table : tables) {
                st.execute("TRUNCATE TABLE `" + table + "`");
            }
            st.execute("SET FOREIGN_KEY_CHECKS = 1");
        } catch (SQLException e) {
            throw new IllegalStateException("테스트 표를 비우지 못했습니다: " + e.getMessage(), e);
        }
    }

    private static String readFixture() {
        try (InputStream in = TestDatabase.class.getResourceAsStream("/fixture.sql")) {
            if (in == null) {
                throw new IllegalStateException("src/test/resources/fixture.sql 이 없습니다.");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("fixture.sql 을 읽지 못했습니다: " + e.getMessage(), e);
        }
    }
}
```

`backend/src/test/java/library/db/SchemaInstallerTest.java`

```java
package library.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import library.TestDatabase;
import org.junit.jupiter.api.Test;

class SchemaInstallerTest {

    @Test
    void refusesTheOriginalClassDatabase() {
        DbConfig legacy = new DbConfig("localhost", 3306, "LibraryDB", "root", "x");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new SchemaInstaller(new Database(legacy), Path.of("..", "sql")));
        assertTrue(e.getMessage().contains("librarydb"), e.getMessage());
    }

    @Test
    void installsAll31Tables() throws SQLException {
        Database db = TestDatabase.fresh();
        assertTrue(db.config().name().endsWith("_test"));
        String sql = "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, db.config().name());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertEquals(31, rs.getInt(1));
            }
        }
    }

    @Test
    void isbnColumnHoldsThirteenDigits() throws SQLException {
        Database db = TestDatabase.fresh();
        String sql = "SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = 'books' AND COLUMN_NAME = 'ISBN'";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, db.config().name());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertEquals("varchar", rs.getString(1));
                assertEquals(13, rs.getInt(2));
            }
        }
    }

    @Test
    void fixtureIsLoaded() throws SQLException {
        Database db = TestDatabase.fresh();
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM books");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            assertEquals(6, rs.getInt(1));
        }
    }
}
```

- [x] **Step 2: 실패 확인**

Run: `mvn -B test "-Dtest=SchemaInstallerTest"`
Expected: 컴파일 오류. `cannot find symbol ... class Database`

- [x] **Step 3: 구현**

`backend/src/main/java/library/db/DataAccessException.java`

```java
package library.db;

/** DB 작업이 실패했을 때. SQLException 을 감싸서 던진다. */
public class DataAccessException extends RuntimeException {
    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
```

`backend/src/main/java/library/db/Database.java`

```java
package library.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * DB 연결을 만드는 한 곳.
 * 쓰는 쪽은 연결이 필요할 때마다 open() 을 부르고 try-with-resources 로 닫는다.
 */
public final class Database {
    private final DbConfig config;

    public Database(DbConfig config) {
        this.config = config;
    }

    public DbConfig config() {
        return config;
    }

    /** 이 시스템의 데이터베이스에 연결한다. */
    public Connection open() {
        try {
            return DriverManager.getConnection(config.jdbcUrl(), config.user(), config.password());
        } catch (SQLException e) {
            throw new DataAccessException(
                    "데이터베이스 " + config.name() + " 에 연결하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 데이터베이스를 지정하지 않고 MySQL 서버에 연결한다. 데이터베이스를 만들거나 지울 때 쓴다. */
    public Connection openServer() {
        try {
            return DriverManager.getConnection(config.serverUrl(), config.user(), config.password());
        } catch (SQLException e) {
            throw new DataAccessException("MySQL 서버에 연결하지 못했습니다: " + e.getMessage(), e);
        }
    }
}
```

`backend/src/main/java/library/db/SchemaInstaller.java`

```java
package library.db;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/** 데이터베이스를 만들고 sql/ 폴더의 스크립트를 적용한다. */
public final class SchemaInstaller {
    /** 수업 때 만든 원본 데이터베이스. 이 프로그램은 이 이름을 만들지도 지우지도 않는다. */
    public static final String PROTECTED_NAME = "librarydb";

    private final Database db;
    private final Path sqlDir;

    public SchemaInstaller(Database db, Path sqlDir) {
        if (db.config().name().equalsIgnoreCase(PROTECTED_NAME)) {
            throw new IllegalArgumentException(PROTECTED_NAME + " 는 수업 때 만든 원본이라 바꾸지 않습니다. "
                    + "db.properties 의 db.name 을 다른 이름으로 정해 주세요.");
        }
        this.db = db;
        this.sqlDir = sqlDir;
    }

    public boolean databaseExists() {
        String sql = "SELECT 1 FROM information_schema.SCHEMATA WHERE SCHEMA_NAME = ?";
        try (Connection c = db.openServer(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, db.config().name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new DataAccessException("데이터베이스가 있는지 확인하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public void create() {
        runOnServer("CREATE DATABASE `" + db.config().name()
                + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
    }

    public void drop() {
        runOnServer("DROP DATABASE IF EXISTS `" + db.config().name() + "`");
    }

    /** 제출 당시 스키마를 만든 뒤 보완 스크립트를 적용한다. */
    public void applySchema() {
        applyScript(sqlDir.resolve("01_schema.sql"));
        applyScript(sqlDir.resolve("02_improvements.sql"));
    }

    public void applyScript(Path file) {
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DataAccessException(file + " 파일을 읽지 못했습니다: " + e.getMessage(), e);
        }
        applySql(text, file.getFileName().toString());
    }

    /** 스크립트 본문을 문장으로 나눠 한 연결에서 차례로 실행한다. label 은 오류 메시지에 쓴다. */
    public void applySql(String text, String label) {
        List<String> statements = SqlSplitter.split(text);
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            for (String sql : statements) {
                try {
                    st.execute(sql);
                } catch (SQLException e) {
                    throw new DataAccessException(
                            label + " 적용 중 오류: " + e.getMessage() + "\n문장: " + firstLine(sql), e);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException(label + " 을 적용하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private void runOnServer(String sql) {
        try (Connection c = db.openServer(); Statement st = c.createStatement()) {
            st.execute(sql);
        } catch (SQLException e) {
            throw new DataAccessException("실행하지 못했습니다 (" + sql + "): " + e.getMessage(), e);
        }
    }

    private static String firstLine(String sql) {
        int newline = sql.indexOf('\n');
        return newline < 0 ? sql : sql.substring(0, newline) + " ...";
    }
}
```

- [x] **Step 4: 통과 확인**

Run: `mvn -B test "-Dtest=SchemaInstallerTest"`
Expected (비밀번호 있음): `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`
Expected (비밀번호 없음): `Tests run: 4, Failures: 0, Errors: 0, Skipped: 3`

---

### Task 5: 기존 `librarydb` 점검 (`LegacyDbReport`)

수업 때 만든 데이터베이스에 데이터나 함수·프로시저·트리거가 남아 있는지 읽기만 해서 확인한다.

**Files:**
- Create: `backend/src/main/java/library/tools/LegacyDbReport.java`
- Modify: `backend/pom.xml` (exec 플러그인 설정)

- [x] **Step 1: exec 플러그인 설정 추가**

`backend/pom.xml`의 `exec-maven-plugin`에 `configuration`을 추가한다. 프로그램이 끝난 뒤 MySQL 드라이버의 정리용 스레드를 기다리지 않게 한다.

```xml
      <plugin>
        <groupId>org.codehaus.mojo</groupId>
        <artifactId>exec-maven-plugin</artifactId>
        <version>3.8.0</version>
        <configuration>
          <cleanupDaemonThreads>false</cleanupDaemonThreads>
        </configuration>
      </plugin>
```

- [x] **Step 2: 구현**

`backend/src/main/java/library/tools/LegacyDbReport.java`

```java
package library.tools;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import library.db.Database;
import library.db.DbConfig;

/** 수업 때 만든 데이터베이스의 내용을 읽기만 해서 보여 준다. 아무것도 바꾸지 않는다. */
public final class LegacyDbReport {
    private LegacyDbReport() {
    }

    public static void main(String[] args) throws SQLException {
        String legacy = args.length > 0 ? args[0] : "librarydb";
        if (!legacy.matches("[A-Za-z0-9_]+")) {
            System.out.println("데이터베이스 이름이 올바르지 않습니다: " + legacy);
            return;
        }
        Database server = new Database(DbConfig.load(Path.of("db.properties")));
        try (Connection c = server.openServer()) {
            List<String[]> tables = rows(c,
                    "SELECT TABLE_NAME FROM information_schema.TABLES "
                            + "WHERE TABLE_SCHEMA = ? AND TABLE_TYPE = 'BASE TABLE' ORDER BY TABLE_NAME", legacy);
            if (tables.isEmpty()) {
                System.out.println(legacy + " 데이터베이스가 없거나 표가 없습니다.");
                return;
            }
            System.out.println("[" + legacy + " 표와 행 수]");
            int withData = 0;
            for (String[] table : tables) {
                long count;
                try (Statement st = c.createStatement();
                     ResultSet rs = st.executeQuery(
                             "SELECT COUNT(*) FROM `" + legacy + "`.`" + table[0] + "`")) {
                    rs.next();
                    count = rs.getLong(1);
                }
                if (count > 0) {
                    withData++;
                }
                System.out.printf("  %-28s %d%n", table[0], count);
            }
            System.out.println("  표 " + tables.size() + "개 중 데이터가 있는 표 " + withData + "개");

            System.out.println("[함수와 프로시저]");
            printAll(rows(c, "SELECT ROUTINE_TYPE, ROUTINE_NAME FROM information_schema.ROUTINES "
                    + "WHERE ROUTINE_SCHEMA = ? ORDER BY ROUTINE_TYPE, ROUTINE_NAME", legacy));

            System.out.println("[트리거]");
            printAll(rows(c, "SELECT TRIGGER_NAME, ACTION_TIMING, EVENT_MANIPULATION, EVENT_OBJECT_TABLE "
                    + "FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = ? ORDER BY TRIGGER_NAME", legacy));
        }
    }

    private static List<String[]> rows(Connection c, String sql, String schema) throws SQLException {
        List<String[]> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                int columns = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    String[] row = new String[columns];
                    for (int i = 0; i < columns; i++) {
                        row[i] = rs.getString(i + 1);
                    }
                    out.add(row);
                }
            }
        }
        return out;
    }

    private static void printAll(List<String[]> rows) {
        if (rows.isEmpty()) {
            System.out.println("  (없음)");
        }
        for (String[] row : rows) {
            System.out.println("  " + String.join("  ", row));
        }
    }
}
```

- [x] **Step 3: 실행해서 결과 확인**

Run: `mvn -q compile exec:java "-Dexec.mainClass=library.tools.LegacyDbReport"`
Expected: 표 목록과 행 수, 함수·프로시저, 트리거 목록이 출력된다.

결과에 따라 다음과 같이 한다.
- 데이터가 없고 함수·프로시저·트리거도 없음: 이 계획대로 진행한다.
- 데이터가 있음: 사용자에게 알리고, 그 데이터를 `04_seed.sql`에 반영할지 정한다.
- 함수·프로시저·트리거가 있음: 사용자에게 알리고, 2단계에서 그 정의를 `sql/03_routines/`의 출발점으로 삼는다.

---

### Task 6: 데이터베이스 설치 프로그램 (`SetupDb`)

**Files:**
- Create: `backend/src/main/java/library/tools/SetupDb.java`

- [x] **Step 1: 구현**

`backend/src/main/java/library/tools/SetupDb.java`

```java
package library.tools;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import library.db.Database;
import library.db.DbConfig;
import library.db.SchemaInstaller;

/**
 * db.properties 의 db.name 데이터베이스를 만들고 스키마와 샘플 데이터를 넣는다.
 * 이미 있으면 아무것도 바꾸지 않는다. --reset 을 붙이면 지우고 다시 만든다.
 */
public final class SetupDb {
    private SetupDb() {
    }

    public static void main(String[] args) throws SQLException {
        boolean reset = List.of(args).contains("--reset");
        Path sqlDir = Path.of("..", "sql");
        Database db = new Database(DbConfig.load(Path.of("db.properties")));
        SchemaInstaller installer = new SchemaInstaller(db, sqlDir);
        String name = db.config().name();

        if (installer.databaseExists() && !reset) {
            System.out.println(name + " 데이터베이스가 이미 있어 아무것도 바꾸지 않았습니다.");
            System.out.println("지우고 처음부터 다시 만들려면 --reset 을 붙여 실행하세요.");
            return;
        }
        if (reset) {
            installer.drop();
        }
        installer.create();
        installer.applySchema();
        installer.applyScript(sqlDir.resolve("04_seed.sql"));

        try (Connection c = db.open(); Statement st = c.createStatement()) {
            System.out.println(name + " 준비 완료");
            System.out.println("  표: " + count(st, "SELECT COUNT(*) FROM information_schema.TABLES "
                    + "WHERE TABLE_SCHEMA = DATABASE()") + "개");
            System.out.println("  도서: " + count(st, "SELECT COUNT(*) FROM books") + "권");
            System.out.println("  회원: " + count(st, "SELECT COUNT(*) FROM members") + "명");
            System.out.println("  대출 중: " + count(st, "SELECT COUNT(*) FROM borrowedbooks") + "권");
        }
    }

    private static long count(Statement st, String sql) throws SQLException {
        try (ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }
}
```

- [x] **Step 2: 실행해서 확인**

Run: `mvn -q compile exec:java "-Dexec.mainClass=library.tools.SetupDb"`
Expected:
```
library_system 준비 완료
  표: 31개
  도서: 24권
  회원: 8명
  대출 중: 5권
```

- [x] **Step 3: 다시 실행해도 바꾸지 않는지 확인**

Run: `mvn -q compile exec:java "-Dexec.mainClass=library.tools.SetupDb"`
Expected: `library_system 데이터베이스가 이미 있어 아무것도 바꾸지 않았습니다.`

---

### Task 7: 도서 검색 (`BookDao.search`, `findById`)

기존 `BookSearch.java`를 옮긴다. 달라지는 점: 부분 검색, 저자·출판사 검색, 분실 상태 표시, `PreparedStatement`.

**Files:**
- Create: `backend/src/main/java/library/model/BookStatus.java`
- Create: `backend/src/main/java/library/model/Book.java`
- Create: `backend/src/main/java/library/dao/BookDao.java`
- Test: `backend/src/test/java/library/dao/BookDaoTest.java`

- [x] **Step 1: 실패하는 테스트 작성**

`backend/src/test/java/library/dao/BookDaoTest.java`

```java
package library.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.stream.Collectors;
import library.TestDatabase;
import library.model.Book;
import library.model.BookStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BookDaoTest {
    private BookDao books;

    @BeforeEach
    void setUp() {
        books = new BookDao(TestDatabase.fresh());
    }

    private Set<String> ids(String keyword) {
        return books.search(keyword).stream().map(Book::bookId).collect(Collectors.toSet());
    }

    @Test
    void findsByPartOfTitle() {
        assertEquals(Set.of("T001", "T002"), ids("데이터"));
    }

    @Test
    void findsByAuthorOrPublisher() {
        assertEquals(Set.of("T003"), ids("박역사"));
        assertEquals(Set.of("T001", "T005"), ids("한빛"));
    }

    @Test
    void blankKeywordReturnsEveryBook() {
        assertEquals(6, books.search("").size());
        assertEquals(6, books.search("   ").size());
        assertEquals(6, books.search(null).size());
    }

    @Test
    void noMatchReturnsEmptyList() {
        assertTrue(books.search("없는책제목").isEmpty());
    }

    @Test
    void percentAndUnderscoreAreSearchedLiterally() {
        assertEquals(Set.of("T005"), ids("100%"));
        assertEquals(Set.of("T005"), ids("%"));
        assertEquals(Set.of(), ids("_"));
    }

    @Test
    void quotesInKeywordAreSafe() {
        assertEquals(Set.of("T006"), ids("It's"));
        assertEquals(Set.of(), ids("' OR '1'='1"));
    }

    @Test
    void reportsStatusOfEachBook() {
        assertEquals(BookStatus.AVAILABLE, books.findById("T001").orElseThrow().status());
        assertEquals(BookStatus.BORROWED, books.findById("T002").orElseThrow().status());
        assertEquals(BookStatus.UNBORROWABLE, books.findById("T003").orElseThrow().status());
        assertEquals(BookStatus.LOST, books.findById("T004").orElseThrow().status());
    }

    @Test
    void readsAllColumns() {
        Book b = books.findById("T001").orElseThrow();
        assertEquals("9790000000011", b.isbn());
        assertEquals("데이터베이스 개론", b.title());
        assertEquals("김데이터", b.author());
        assertEquals("한빛", b.publisher());
        assertEquals("제1자료실", b.storageRoom());
        assertEquals(2, b.genreId());
        assertEquals("과학", b.genreName());
    }

    @Test
    void bookWithoutGenreHasNullGenre() {
        Book b = books.findById("T005").orElseThrow();
        assertNull(b.genreId());
        assertNull(b.genreName());
    }

    @Test
    void findByIdOfUnknownBookIsEmpty() {
        assertTrue(books.findById("NOPE").isEmpty());
    }
}
```

- [x] **Step 2: 실패 확인**

Run: `mvn -B test "-Dtest=BookDaoTest"`
Expected: 컴파일 오류. `cannot find symbol ... class BookDao`

- [x] **Step 3: 구현**

`backend/src/main/java/library/model/BookStatus.java`

```java
package library.model;

/** 도서의 현재 상태. 여러 조건에 해당하면 아래쪽(분실)이 우선한다. */
public enum BookStatus {
    AVAILABLE("대출 가능"),
    BORROWED("대출 중"),
    UNBORROWABLE("대출 불가"),
    LOST("분실");

    private final String label;

    BookStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
```

`backend/src/main/java/library/model/Book.java`

```java
package library.model;

/** 조회한 도서 한 권. genreId 와 genreName 은 장르가 지정되지 않은 책이면 null. */
public record Book(String bookId, String isbn, String title, String author, String publisher,
                   String storageRoom, Integer genreId, String genreName, BookStatus status) {
}
```

`backend/src/main/java/library/dao/BookDao.java`

```java
package library.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;
import library.model.Book;
import library.model.BookStatus;

/** books 표와 도서 상태(대출 중, 대출 불가, 분실)를 다룬다. */
public final class BookDao {
    private static final String SELECT_BOOKS = """
            SELECT b.BookID, b.ISBN, b.Title, b.Author, b.Publisher, b.StorageRoom, b.GenreID, g.GenreName,
                   (br.BookID IS NOT NULL) AS borrowed,
                   (ub.BookID IS NOT NULL) AS unborrowable,
                   (lb.BookID IS NOT NULL) AS lost
            FROM books b
            LEFT JOIN bookgenres g ON b.GenreID = g.GenreID
            LEFT JOIN borrowedbooks br ON b.BookID = br.BookID
            LEFT JOIN unborrowablebooks ub ON b.BookID = ub.BookID
            LEFT JOIN lostbooks lb ON b.BookID = lb.BookID
            """;

    private final Database db;

    public BookDao(Database db) {
        this.db = db;
    }

    /** 제목, 저자, 출판사 중 어디든 검색어가 들어 있는 도서. 검색어가 비어 있으면 전체. */
    public List<Book> search(String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        String sql = SELECT_BOOKS
                + (kw.isEmpty() ? "" : "WHERE b.Title LIKE ? OR b.Author LIKE ? OR b.Publisher LIKE ? ")
                + "ORDER BY b.Title, b.BookID";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (!kw.isEmpty()) {
                String pattern = "%" + escapeLike(kw) + "%";
                ps.setString(1, pattern);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Book> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(toBook(rs));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("도서를 검색하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public Optional<Book> findById(String bookId) {
        String sql = SELECT_BOOKS + "WHERE b.BookID = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(toBook(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("도서를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** LIKE 에서 특별한 뜻을 가진 글자(%, _, \)를 글자 그대로 찾도록 바꾼다. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static Book toBook(ResultSet rs) throws SQLException {
        BookStatus status = rs.getBoolean("lost") ? BookStatus.LOST
                : rs.getBoolean("unborrowable") ? BookStatus.UNBORROWABLE
                : rs.getBoolean("borrowed") ? BookStatus.BORROWED
                : BookStatus.AVAILABLE;
        return new Book(rs.getString("BookID"), rs.getString("ISBN"), rs.getString("Title"),
                rs.getString("Author"), rs.getString("Publisher"), rs.getString("StorageRoom"),
                rs.getObject("GenreID", Integer.class), rs.getString("GenreName"), status);
    }
}
```

- [x] **Step 4: 통과 확인**

Run: `mvn -B test "-Dtest=BookDaoTest"`
Expected: `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0`

---

### Task 8: 신규 도서 등록 (`BookDao.insert`)

기존 `newBook.java`를 옮긴다.

**Files:**
- Create: `backend/src/main/java/library/model/NewBook.java`
- Modify: `backend/src/main/java/library/dao/BookDao.java`
- Test: `backend/src/test/java/library/dao/BookDaoInsertTest.java`

- [x] **Step 1: 실패하는 테스트 작성**

`backend/src/test/java/library/dao/BookDaoInsertTest.java`

```java
package library.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import library.TestDatabase;
import library.db.DataAccessException;
import library.model.Book;
import library.model.BookStatus;
import library.model.NewBook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BookDaoInsertTest {
    private BookDao books;

    @BeforeEach
    void setUp() {
        books = new BookDao(TestDatabase.fresh());
    }

    @Test
    void insertedBookCanBeReadBack() {
        books.insert(new NewBook("T100", "9790000000103", "새로 들어온 책", "새 저자", "새 출판사", "제1자료실", 1));

        Book b = books.findById("T100").orElseThrow();
        assertEquals("9790000000103", b.isbn());
        assertEquals("새로 들어온 책", b.title());
        assertEquals("새 저자", b.author());
        assertEquals("새 출판사", b.publisher());
        assertEquals("제1자료실", b.storageRoom());
        assertEquals("소설", b.genreName());
        assertEquals(BookStatus.AVAILABLE, b.status());
    }

    @Test
    void genreIsOptional() {
        books.insert(new NewBook("T101", "9790000000110", "장르 없는 책", "저자", "출판사", "제1자료실", null));
        assertNull(books.findById("T101").orElseThrow().genreId());
    }

    @Test
    void titleWithQuoteIsStoredAsIs() {
        books.insert(new NewBook("T102", "9790000000127", "It's a '; DROP TABLE books; --", "저자", "출판사", "제1자료실", 1));
        assertEquals("It's a '; DROP TABLE books; --", books.findById("T102").orElseThrow().title());
        assertEquals(7, books.search("").size());
    }

    @Test
    void duplicateBookIdFails() {
        NewBook duplicate = new NewBook("T001", "9790000000134", "중복", "저자", "출판사", "제1자료실", 1);
        assertThrows(DataAccessException.class, () -> books.insert(duplicate));
        assertEquals("데이터베이스 개론", books.findById("T001").orElseThrow().title());
    }

    @Test
    void unknownGenreFails() {
        NewBook unknownGenre = new NewBook("T103", "9790000000141", "책", "저자", "출판사", "제1자료실", 999);
        assertThrows(DataAccessException.class, () -> books.insert(unknownGenre));
    }
}
```

- [x] **Step 2: 실패 확인**

Run: `mvn -B test "-Dtest=BookDaoInsertTest"`
Expected: 컴파일 오류. `cannot find symbol ... class NewBook`

- [x] **Step 3: 구현**

`backend/src/main/java/library/model/NewBook.java`

```java
package library.model;

/** 새로 등록할 도서의 입력값. genreId 는 없으면 null. */
public record NewBook(String bookId, String isbn, String title, String author, String publisher,
                      String storageRoom, Integer genreId) {
}
```

`backend/src/main/java/library/dao/BookDao.java`의 `findById` 아래에 추가하고, import에 `java.sql.Types`와 `library.model.NewBook`을 추가한다.

```java
    /** 도서를 등록한다. 도서ID 가 이미 있거나 없는 장르이면 DataAccessException. */
    public void insert(NewBook book) {
        String sql = "INSERT INTO books (BookID, ISBN, Title, Author, Publisher, StorageRoom, GenreID) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, book.bookId());
            ps.setString(2, book.isbn());
            ps.setString(3, book.title());
            ps.setString(4, book.author());
            ps.setString(5, book.publisher());
            ps.setString(6, book.storageRoom());
            ps.setObject(7, book.genreId(), Types.INTEGER);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("도서를 등록하지 못했습니다: " + e.getMessage(), e);
        }
    }
```

- [x] **Step 4: 통과 확인**

Run: `mvn -B test "-Dtest=BookDaoInsertTest"`
Expected: `Tests run: 5, Failures: 0, Errors: 0, Skipped: 0`

---

### Task 9: 도서 반납 (`LoanDao.returnBook`)

기존 `returnbook.java`를 옮긴다. 연체 판정과 대출 이력은 2단계에서 다룬다.

**Files:**
- Create: `backend/src/main/java/library/dao/LoanDao.java`
- Test: `backend/src/test/java/library/dao/LoanDaoTest.java`

- [x] **Step 1: 실패하는 테스트 작성**

`backend/src/test/java/library/dao/LoanDaoTest.java`

```java
package library.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import library.TestDatabase;
import library.db.Database;
import library.model.BookStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LoanDaoTest {
    private LoanDao loans;
    private BookDao books;

    @BeforeEach
    void setUp() {
        Database db = TestDatabase.fresh();
        loans = new LoanDao(db);
        books = new BookDao(db);
    }

    @Test
    void returningABorrowedBookMakesItAvailable() {
        assertEquals(BookStatus.BORROWED, books.findById("T002").orElseThrow().status());

        assertTrue(loans.returnBook("T002"));

        assertEquals(BookStatus.AVAILABLE, books.findById("T002").orElseThrow().status());
    }

    @Test
    void returningABookThatIsNotOnLoanReportsFalse() {
        assertFalse(loans.returnBook("T001"));
    }

    @Test
    void returningTwiceReportsFalseTheSecondTime() {
        assertTrue(loans.returnBook("T002"));
        assertFalse(loans.returnBook("T002"));
    }

    @Test
    void returningAnUnknownBookReportsFalse() {
        assertFalse(loans.returnBook("NOPE"));
    }
}
```

- [x] **Step 2: 실패 확인**

Run: `mvn -B test "-Dtest=LoanDaoTest"`
Expected: 컴파일 오류. `cannot find symbol ... class LoanDao`

- [x] **Step 3: 구현**

`backend/src/main/java/library/dao/LoanDao.java`

```java
package library.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import library.db.DataAccessException;
import library.db.Database;

/** borrowedbooks 표(대출 중인 도서)를 다룬다. */
public final class LoanDao {
    private final Database db;

    public LoanDao(Database db) {
        this.db = db;
    }

    /** 대출 중인 도서를 반납 처리한다. 대출 중이 아니었으면 false. */
    public boolean returnBook(String bookId) {
        String sql = "DELETE FROM borrowedbooks WHERE BookID = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("반납을 처리하지 못했습니다: " + e.getMessage(), e);
        }
    }
}
```

- [x] **Step 4: 통과 확인**

Run: `mvn -B test "-Dtest=LoanDaoTest"`
Expected: `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`

---

### Task 10: 콘솔 메뉴 (`ConsoleApp`)

기존 프로그램 3개를 메뉴 하나로 합친다. 입출력만 맡고 일은 DAO가 한다.

**Files:**
- Create: `backend/src/main/java/library/tools/ConsoleApp.java`

- [x] **Step 1: 구현**

`backend/src/main/java/library/tools/ConsoleApp.java`

```java
package library.tools;

import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.List;
import java.util.Scanner;
import library.dao.BookDao;
import library.dao.LoanDao;
import library.db.DataAccessException;
import library.db.Database;
import library.db.DbConfig;
import library.model.Book;
import library.model.NewBook;

/** 기존 콘솔 프로그램 3개(검색, 신규 등록, 반납)를 메뉴 하나로 합친 것. */
public final class ConsoleApp {
    private static final String ROW = "%-7s %-26s %-18s %-14s %-7s %-14s %-12s %s%n";

    private ConsoleApp() {
    }

    public static void main(String[] args) {
        Database db = new Database(DbConfig.load(Path.of("db.properties")));
        BookDao books = new BookDao(db);
        LoanDao loans = new LoanDao(db);
        Charset charset = System.console() != null ? System.console().charset() : Charset.defaultCharset();
        Scanner in = new Scanner(System.in, charset);

        while (true) {
            System.out.println();
            System.out.println("1) 도서 검색   2) 신규 도서 등록   3) 도서 반납   0) 종료");
            System.out.print("선택: ");
            if (!in.hasNextLine()) {
                return;
            }
            String choice = in.nextLine().trim();
            try {
                switch (choice) {
                    case "1" -> search(in, books);
                    case "2" -> register(in, books);
                    case "3" -> giveBack(in, loans);
                    case "0" -> {
                        return;
                    }
                    default -> System.out.println("0~3 중에서 골라 주세요.");
                }
            } catch (DataAccessException e) {
                System.out.println("오류: " + e.getMessage());
            }
        }
    }

    private static String ask(Scanner in, String label) {
        System.out.print(label + ": ");
        return in.hasNextLine() ? in.nextLine().trim() : "";
    }

    private static String orDash(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static void search(Scanner in, BookDao books) {
        List<Book> found = books.search(ask(in, "검색어 (제목, 저자, 출판사 / 비우면 전체)"));
        if (found.isEmpty()) {
            System.out.println("검색 결과가 없습니다.");
            return;
        }
        System.out.printf(ROW, "도서ID", "제목", "저자", "출판사", "장르", "ISBN", "자료실", "상태");
        for (Book b : found) {
            System.out.printf(ROW, b.bookId(), orDash(b.title()), orDash(b.author()), orDash(b.publisher()),
                    orDash(b.genreName()), orDash(b.isbn()), orDash(b.storageRoom()), b.status().label());
        }
        System.out.println(found.size() + "권");
    }

    private static void register(Scanner in, BookDao books) {
        String id = ask(in, "도서ID");
        if (id.isEmpty()) {
            System.out.println("도서ID는 비울 수 없습니다.");
            return;
        }
        if (books.findById(id).isPresent()) {
            System.out.println("이미 있는 도서ID입니다: " + id);
            return;
        }
        String title = ask(in, "제목");
        String author = ask(in, "저자");
        String publisher = ask(in, "출판사");
        String isbn = ask(in, "ISBN (숫자 13자리)");
        String storageRoom = ask(in, "자료실");
        String genreText = ask(in, "장르ID (없으면 비움)");
        Integer genreId;
        try {
            genreId = genreText.isEmpty() ? null : Integer.valueOf(genreText);
        } catch (NumberFormatException e) {
            System.out.println("장르ID는 숫자여야 합니다.");
            return;
        }
        books.insert(new NewBook(id, isbn, title, author, publisher, storageRoom, genreId));
        System.out.println("등록했습니다: " + id);
    }

    private static void giveBack(Scanner in, LoanDao loans) {
        String id = ask(in, "도서ID");
        System.out.println(loans.returnBook(id) ? "반납 처리했습니다: " + id : "대출 중인 도서가 아닙니다: " + id);
    }
}
```

- [x] **Step 2: 실행해서 확인**

Run: `mvn -q compile exec:java "-Dexec.mainClass=library.tools.ConsoleApp"`

| 입력 | 기대 결과 |
|---|---|
| `1`, `Clean` | `B0016 Clean Code ... 대출 중` 한 줄, `1권` |
| `3`, `B0016` | `반납 처리했습니다: B0016` |
| `1`, `Clean` | `B0016 Clean Code ... 대출 가능` |
| `3`, `B0016` | `대출 중인 도서가 아닙니다: B0016` |
| `2`, `B0001` | `이미 있는 도서ID입니다: B0001` |
| `0` | 종료 |

확인 후 `SetupDb --reset`으로 샘플 데이터를 처음 상태로 되돌린다.

Run: `mvn -q compile exec:java "-Dexec.mainClass=library.tools.SetupDb" "-Dexec.args=--reset"`

---

### Task 11: 전체 확인

- [x] **Step 1: 전체 테스트**

Run: `mvn -B test`
Expected: `Tests run: 40, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`

(DbConfigTest 8, SqlSplitterTest 9, SchemaInstallerTest 4, BookDaoTest 10, BookDaoInsertTest 5, LoanDaoTest 4)

- [x] **Step 2: 원본 `librarydb`가 그대로인지 확인**

Run: `mvn -q compile exec:java "-Dexec.mainClass=library.tools.LegacyDbReport"`
Expected: Task 5에서 본 것과 같은 표 목록과 행 수

- [x] **Step 3: 설계 문서의 0단계 완료 기준과 대조**

완료 기준: 터미널에서 검색·등록·반납이 샘플 데이터로 동작하고 테스트 통과.
