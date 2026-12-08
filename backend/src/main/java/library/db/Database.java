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
