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
