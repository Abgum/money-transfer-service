package com.moneytransfer.support;

import java.util.ArrayList;
import java.util.List;

import org.hibernate.cfg.JdbcSettings;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Captures the SQL issued by a piece of work. Hibernate's own statistics count the whole application, so the relay
 * and the consumer running in the background would distort them. This records only the calling thread's queries.
 */
@TestConfiguration
public class SqlRecorder implements StatementInspector {

    private static final ThreadLocal<List<String>> RECORDED = new ThreadLocal<>();

    @Bean
    HibernatePropertiesCustomizer registerRecorder() {
        return properties -> properties.put(JdbcSettings.STATEMENT_INSPECTOR, this);
    }

    public static List<String> record(Runnable work) {
        RECORDED.set(new ArrayList<>());
        try {
            work.run();
            return RECORDED.get();
        } finally {
            RECORDED.remove();
        }
    }

    @Override
    public String inspect(String sql) {
        List<String> statements = RECORDED.get();
        if (statements != null) {
            statements.add(sql);
        }
        return sql;
    }
}
