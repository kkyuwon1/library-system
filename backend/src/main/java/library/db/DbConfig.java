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

    /** 비밀번호가 로그나 오류 메시지에 찍히지 않도록 가린다. */
    @Override
    public String toString() {
        return "DbConfig[" + user + "@" + host + ":" + port + "/" + name + "]";
    }
}
