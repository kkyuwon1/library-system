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
    void delimiterLinesSwitchTheSeparator() {
        String script = """
                DROP FUNCTION IF EXISTS f;
                DELIMITER //
                CREATE FUNCTION f() RETURNS INT DETERMINISTIC
                BEGIN
                  RETURN 1;
                END //
                delimiter ;
                SELECT f();
                """;
        assertEquals(List.of(
                "DROP FUNCTION IF EXISTS f",
                "CREATE FUNCTION f() RETURNS INT DETERMINISTIC\nBEGIN\n  RETURN 1;\nEND",
                "SELECT f()"), SqlSplitter.split(script));
    }

    @Test
    void delimiterWordInsideStatementIsNotACommand() {
        assertEquals(List.of("SELECT 'DELIMITER //' AS x"), SqlSplitter.split("SELECT 'DELIMITER //' AS x;"));
    }

    @Test
    void originalSchemaHas31CreateTables() throws IOException {
        String schema = Files.readString(Path.of("..", "sql", "01_schema.sql"));
        long creates = SqlSplitter.split(schema).stream().filter(s -> s.startsWith("CREATE TABLE")).count();
        assertEquals(31, creates);
    }
}
