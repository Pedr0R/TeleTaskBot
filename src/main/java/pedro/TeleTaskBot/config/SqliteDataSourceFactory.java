package pedro.TeleTaskBot.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/**
 * Factory do DataSource SQLite configurado para operação segura em ambiente multithread:
 * - PRAGMA journal_mode=WAL (permite leituras concorrentes sem travar durante escritas)
 * - PRAGMA busy_timeout=5000 (espera até 5s em vez de falhar imediatamente com SQLITE_BUSY)
 * - PRAGMA synchronous=NORMAL (bom equilíbrio entre segurança e desempenho no modo WAL)
 * - PRAGMA foreign_keys=ON (integridade referencial)
 * - maximumPoolSize=1 (serializa escritas entre threads internas do Spring: Telegram, schedulers e API)
 */
public class SqliteDataSourceFactory {

    public static HikariDataSource create(String dbFilePath) {
        HikariConfig config = new HikariConfig();
        String normalizedPath = dbFilePath.replace("\\", "/");
        config.setJdbcUrl("jdbc:sqlite:" + normalizedPath
                + "?journal_mode=WAL&busy_timeout=5000&synchronous=NORMAL&foreign_keys=ON");
        config.setDriverClassName("org.sqlite.JDBC");
        config.setPoolName("teletaskbot-sqlite-pool");
        config.setMaximumPoolSize(1);
        return new HikariDataSource(config);
    }
}
