package library.db;

import java.util.ArrayList;
import java.util.List;

/**
 * SQL 스크립트를 문장 단위로 나눈다.
 * 따옴표 안의 세미콜론은 구분자로 보지 않고, 주석은 버린다.
 * 단, MySQL 이 실제로 실행하는 주석은 남긴다 (느낌표로 시작하는 블록 주석).
 * 문장 맨 앞의 {@code DELIMITER //} 같은 줄은 mysql 클라이언트처럼 구분자를 바꾼다.
 */
public final class SqlSplitter {
    private SqlSplitter() {
    }

    public static List<String> split(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        String delimiter = ";";
        int n = script.length();
        int i = 0;
        while (i < n) {
            char c = script.charAt(i);
            char next = i + 1 < n ? script.charAt(i + 1) : '\0';
            if (current.toString().isBlank() && startsWithDelimiterCommand(script, i)) {
                // mysql 클라이언트의 DELIMITER 명령: 함수·프로시저 본문의 ; 를 문장 끝으로 보지 않게 구분자를 바꾼다.
                int end = lineEnd(script, i);
                String value = script.substring(i + DELIMITER_COMMAND.length(), end).trim();
                if (!value.isEmpty()) {
                    delimiter = value;
                }
                current.setLength(0);
                i = end;
            } else if (script.startsWith(delimiter, i)) {
                flush(statements, current);
                i += delimiter.length();
            } else if (c == '\'' || c == '"' || c == '`') {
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
            } else {
                current.append(c);
                i++;
            }
        }
        flush(statements, current);
        return statements;
    }

    private static final String DELIMITER_COMMAND = "DELIMITER";

    private static boolean startsWithDelimiterCommand(String s, int i) {
        int after = i + DELIMITER_COMMAND.length();
        return s.regionMatches(true, i, DELIMITER_COMMAND, 0, DELIMITER_COMMAND.length())
                && after < s.length() && Character.isWhitespace(s.charAt(after));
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
