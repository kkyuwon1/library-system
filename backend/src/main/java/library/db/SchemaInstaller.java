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

    /** 제출 당시 스키마를 만든 뒤 보완 스크립트와 함수·프로시저·트리거를 적용한다. */
    public void applySchema() {
        applyScript(sqlDir.resolve("01_schema.sql"));
        applyScript(sqlDir.resolve("02_improvements.sql"));
        applyScript(sqlDir.resolve("03_routines.sql"));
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
