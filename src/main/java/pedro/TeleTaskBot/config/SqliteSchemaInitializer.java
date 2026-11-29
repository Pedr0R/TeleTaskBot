package pedro.TeleTaskBot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Garante índices UNIQUE no SQLite independentemente das limitações de DDL
 * do SQLiteDialect do Hibernate (que não suporta ALTER TABLE ADD CONSTRAINT).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SqliteSchemaInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SqliteSchemaInitializer.class);

    private final JdbcTemplate jdbcTemplate;

    public SqliteSchemaInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbcTemplate.execute("""
                DELETE FROM daily_report_log
                WHERE id NOT IN (
                    SELECT MAX(id) FROM daily_report_log GROUP BY chat_id, report_date
                )
                """);

        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uk_daily_report_chat_date
                ON daily_report_log (chat_id, report_date)
                """);

        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uk_task_event_history_idempotency_key
                ON task_event_history (idempotency_key)
                """);

        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_task_event_history_chat_occurred
                ON task_event_history (chat_id, occurred_at)
                """);

        log.info("Índices UNIQUE do SQLite verificados (daily_report_log e task_event_history).");
    }
}
