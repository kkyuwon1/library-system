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
            System.out.println("지우고 처음부터 다시 만들려면 README 의 \"샘플 데이터로 되돌리기\" 명령(--reset)을 실행하세요.");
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
