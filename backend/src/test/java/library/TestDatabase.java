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
