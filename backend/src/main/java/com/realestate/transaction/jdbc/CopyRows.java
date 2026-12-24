package com.realestate.transaction.jdbc;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;
import org.springframework.jdbc.UncategorizedSQLException;

/**
 * PostgreSQL 의 COPY 로 줄을 한꺼번에 흘려 넣는다. 수백만 줄을 INSERT 로 넣으면 너무 오래 걸려서 쓴다.
 * 값은 글자로 넘기고 DB 가 칸 타입에 맞게 읽는다. null 은 빈 칸(NULL)이 된다.
 * 끝나면 {@link #finish()} 를 불러야 줄이 들어간다. finish 하지 않고 닫히면 넣던 줄을 버린다.
 * <pre>
 * try (CopyRows rows = new CopyRows(connection, table, columns)) {
 *     rows.row(...);
 *     rows.finish();
 * }
 * </pre>
 */
public final class CopyRows implements AutoCloseable {

    private static final int FLUSH_CHARS = 1 << 20;

    private final CopyIn copy;
    private final StringBuilder buffer = new StringBuilder(FLUSH_CHARS + 4096);
    private long rows;

    /**
     * @param table   넣을 테이블
     * @param columns 칸 이름을 쉼표로 이은 것. {@link #row} 에 넘기는 값의 순서와 같아야 한다
     */
    public CopyRows(Connection connection, String table, String columns) throws SQLException {
        this.copy = connection.unwrap(PGConnection.class).getCopyAPI()
                .copyIn("COPY " + table + " (" + columns + ") FROM STDIN");
    }

    /**
     * 한 줄을 더한다. 파일을 읽는 콜백 안에서도 부를 수 있게 checked 예외를 내지 않는다.
     *
     * @throws UncategorizedSQLException 모아 둔 줄을 DB 로 보내다 실패했을 때
     */
    public void row(String... values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                buffer.append('\t');
            }
            append(values[i]);
        }
        buffer.append('\n');
        rows++;
        if (buffer.length() >= FLUSH_CHARS) {
            try {
                flush();
            } catch (SQLException e) {
                throw new UncategorizedSQLException("COPY", null, e);
            }
        }
    }

    public long rows() {
        return rows;
    }

    /** 남은 줄을 보내고 COPY 를 끝낸다. 이것을 불러야 줄이 들어간다. */
    public void finish() throws SQLException {
        flush();
        copy.endCopy();
    }

    /** {@link #finish()} 하지 않고 닫히면 넣던 줄을 모두 버린다. finish 뒤에는 아무 일도 하지 않는다. */
    @Override
    public void close() {
        try {
            if (copy.isActive()) {
                copy.cancelCopy();
            }
        } catch (SQLException e) {
            // 이미 끊긴 연결이면 버릴 것도 없다
        }
    }

    private void flush() throws SQLException {
        byte[] bytes = buffer.toString().getBytes(StandardCharsets.UTF_8);
        copy.writeToCopy(bytes, 0, bytes.length);
        buffer.setLength(0);
    }

    /** COPY 글 형식의 규칙대로 구분자와 줄바꿈, 역슬래시를 바꿔 적는다. NULL 은 \N 이다. */
    private void append(String value) {
        if (value == null) {
            buffer.append("\\N");
            return;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> buffer.append("\\\\");
                case '\t' -> buffer.append("\\t");
                case '\n' -> buffer.append("\\n");
                case '\r' -> buffer.append("\\r");
                case '\0' -> { }
                default -> buffer.append(c);
            }
        }
    }
}
