package pedro.TeleTaskBot.database;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pedro.TeleTaskBot.config.SqliteDataSourceFactory;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteConcurrencyTest {

    @TempDir
    Path tempDir;

    @Test
    void deveAtivarModoWalNoBanco() throws Exception {
        String dbPath = tempDir.resolve("teletaskbot-wal.db").toString();

        try (HikariDataSource ds = SqliteDataSourceFactory.create(dbPath);
             Connection conn = ds.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA journal_mode;")) {

            assertTrue(rs.next());
            String journalMode = rs.getString(1);
            assertEquals("wal", journalMode.toLowerCase(),
                    "O SQLite deve operar em modo WAL para permitir leituras concorrentes durante escritas");
        }
    }

    @Test
    void deveSuportarEscritasELeiturasConcorrentesSemSqliteBusy() throws Exception {
        String dbPath = tempDir.resolve("teletaskbot-concurrency.db").toString();

        int writerThreads = 4;
        int readerThreads = 4;
        int insertsPerWriter = 25;
        int expectedTotalRows = writerThreads * insertsPerWriter;

        try (HikariDataSource ds = SqliteDataSourceFactory.create(dbPath)) {
            // Cria a tabela inicial
            try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("""
                        CREATE TABLE IF NOT EXISTS tb_concurrency_test (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            worker TEXT NOT NULL,
                            seq INTEGER NOT NULL
                        )
                        """);
            }

            ExecutorService pool = Executors.newFixedThreadPool(writerThreads + readerThreads);
            // CountDownLatch garante que todas as threads larguem juntas no mesmo instante
            CountDownLatch startGate = new CountDownLatch(1);
            CountDownLatch doneGate = new CountDownLatch(writerThreads + readerThreads);
            List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());

            // Threads escritoras (simulando polling do Telegram + @Scheduled + API interna)
            for (int w = 0; w < writerThreads; w++) {
                final String workerName = "writer-" + w;
                pool.submit(() -> {
                    try {
                        startGate.await();
                        for (int i = 0; i < insertsPerWriter; i++) {
                            try (Connection conn = ds.getConnection();
                                 PreparedStatement ps = conn.prepareStatement(
                                         "INSERT INTO tb_concurrency_test (worker, seq) VALUES (?, ?)")) {
                                ps.setString(1, workerName);
                                ps.setInt(2, i);
                                ps.executeUpdate();
                            }
                        }
                    } catch (Throwable t) {
                        errors.add(t);
                    } finally {
                        doneGate.countDown();
                    }
                });
            }

            // Threads leitoras simultâneas
            for (int r = 0; r < readerThreads; r++) {
                pool.submit(() -> {
                    try {
                        startGate.await();
                        for (int i = 0; i < insertsPerWriter; i++) {
                            try (Connection conn = ds.getConnection();
                                 Statement stmt = conn.createStatement();
                                 ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM tb_concurrency_test")) {
                                rs.next();
                            }
                        }
                    } catch (Throwable t) {
                        errors.add(t);
                    } finally {
                        doneGate.countDown();
                    }
                });
            }

            // Libera todas as threads ao mesmo tempo
            startGate.countDown();
            assertTrue(doneGate.await(30, TimeUnit.SECONDS), "As threads concorrentes não finalizaram a tempo");
            pool.shutdown();

            // Verifica se houve algum erro (ex: SQLITE_BUSY / database is locked)
            assertTrue(errors.isEmpty(),
                    () -> "Erros de concorrência encontrados (" + errors.size() + "). Primeiro erro: " + errors.get(0));

            // Garante integridade total: nenhum registro perdido
            try (Connection conn = ds.getConnection();
                 Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM tb_concurrency_test")) {
                assertTrue(rs.next());
                assertEquals(expectedTotalRows, rs.getInt(1), "Todas as inserções concorrentes devem ser persistidas");
            }
        }
    }
}
