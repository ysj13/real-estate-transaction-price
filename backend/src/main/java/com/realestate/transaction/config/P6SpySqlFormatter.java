package com.realestate.transaction.config;

import com.p6spy.engine.spy.appender.MessageFormattingStrategy;
import org.hibernate.engine.jdbc.internal.FormatStyle;

import java.util.Locale;

/**
 * p6spy 로그 형식. 값이 채워진 SQL을 Hibernate 정렬기로 줄바꿈해 실행 시간과 함께 남긴다.
 * src/main/resources/spy.properties 의 logMessageFormat 에 등록되어 있다.
 */
public class P6SpySqlFormatter implements MessageFormattingStrategy {

    @Override
    public String formatMessage(int connectionId, String now, long elapsed, String category,
                                String prepared, String sql, String url) {
        if (sql == null || sql.isBlank()) {
            return "";
        }
        return "took %dms | connection %d%s".formatted(elapsed, connectionId, format(sql));
    }

    private String format(String sql) {
        String trimmed = sql.trim().toLowerCase(Locale.ROOT);
        boolean ddl = trimmed.startsWith("create") || trimmed.startsWith("alter") || trimmed.startsWith("comment");
        return (ddl ? FormatStyle.DDL : FormatStyle.BASIC).getFormatter().format(sql);
    }
}
