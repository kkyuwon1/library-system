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
                System.out.println("[이 MySQL 서버에 있는 데이터베이스]");
                List<String[]> schemas = new ArrayList<>();
                try (Statement st = c.createStatement();
                     ResultSet rs = st.executeQuery("SELECT SCHEMA_NAME FROM information_schema.SCHEMATA "
                             + "WHERE SCHEMA_NAME NOT IN ('mysql', 'sys', 'information_schema', 'performance_schema') "
                             + "ORDER BY SCHEMA_NAME")) {
                    while (rs.next()) {
                        schemas.add(new String[] {rs.getString(1)});
                    }
                }
                printAll(schemas);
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
