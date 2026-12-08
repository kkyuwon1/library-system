package library.db;

/** db.properties 가 없거나 내용이 잘못되었을 때. 메시지는 사용자에게 그대로 보여 준다. */
public class ConfigException extends RuntimeException {
    public ConfigException(String message) {
        super(message);
    }
}
