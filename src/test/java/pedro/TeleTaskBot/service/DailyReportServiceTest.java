package pedro.TeleTaskBot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pedro.TeleTaskBot.model.DailyReportLog;
import pedro.TeleTaskBot.model.DailyReportStatus;
import pedro.TeleTaskBot.repository.DailyReportLogRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class DailyReportServiceTest {

    private static final long CHAT_ID = 8303602615L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 28);

    @Mock
    private DailyReportLogRepository repository;

    private Map<String, DailyReportLog> dbTable;

    @BeforeEach
    void setUp() {
        dbTable = new ConcurrentHashMap<>();

        lenient().when(repository.claimNew(anyLong(), anyString(), anyString())).thenAnswer(inv -> {
            long chatId = inv.getArgument(0);
            String date = inv.getArgument(1);
            String updatedAt = inv.getArgument(2);
            String key = chatId + ":" + date;
            DailyReportLog created = new DailyReportLog(chatId, date, DailyReportStatus.CLAIMED, updatedAt);
            return dbTable.putIfAbsent(key, created) == null ? 1 : 0;
        });

        lenient().when(repository.reclaimFailedOrStale(anyLong(), anyString(), anyString(), anyString())).thenAnswer(inv -> {
            long chatId = inv.getArgument(0);
            String date = inv.getArgument(1);
            String updatedAt = inv.getArgument(2);
            String staleThreshold = inv.getArgument(3);
            String key = chatId + ":" + date;
            AtomicInteger updated = new AtomicInteger(0);
            dbTable.computeIfPresent(key, (k, existing) -> {
                boolean isFailed = existing.getStatus() == DailyReportStatus.FAILED;
                boolean isStaleClaimed = existing.getStatus() == DailyReportStatus.CLAIMED
                        && existing.getUpdatedAt().compareTo(staleThreshold) < 0;
                if (isFailed || isStaleClaimed) {
                    existing.setStatus(DailyReportStatus.CLAIMED);
                    existing.setUpdatedAt(updatedAt);
                    updated.set(1);
                }
                return existing;
            });
            return updated.get();
        });

        lenient().when(repository.updateStatus(anyLong(), anyString(), anyString(), anyString())).thenAnswer(inv -> {
            long chatId = inv.getArgument(0);
            String date = inv.getArgument(1);
            DailyReportStatus status = DailyReportStatus.valueOf(inv.getArgument(2));
            String updatedAt = inv.getArgument(3);
            String key = chatId + ":" + date;
            DailyReportLog existing = dbTable.get(key);
            if (existing == null) {
                return 0;
            }
            existing.setStatus(status);
            existing.setUpdatedAt(updatedAt);
            return 1;
        });
    }

    @Test
    void cincoThreadsSimultaneasDevemEnviarRelatorioExatamenteUmaVez() throws Exception {
        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(2026, 11, 28, 7, 0, 0, 0, DailyReportService.SAO_PAULO_ZONE).toInstant(),
                DailyReportService.SAO_PAULO_ZONE);
        DailyReportService service = new DailyReportService(repository, fixedClock);

        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrier = new CyclicBarrier(threads);
        AtomicInteger sendCalls = new AtomicInteger(0);

        Future<?>[] futures = new Future<?>[threads];
        for (int i = 0; i < threads; i++) {
            futures[i] = pool.submit(() -> {
                try {
                    barrier.await(5, TimeUnit.SECONDS);
                    service.sendDailyReportIfPending(CHAT_ID, TODAY, () -> {
                        sendCalls.incrementAndGet();
                        return true;
                    });
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }

        for (Future<?> future : futures) {
            future.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertEquals(1, sendCalls.get(), "Relatório deve ser enviado exatamente 1 vez sob 5 threads simultâneas");
        assertEquals(DailyReportStatus.SENT, dbTable.get(CHAT_ID + ":" + TODAY).getStatus());
    }

    @Test
    void falhaNoEnvioMarcaComoFailedEPermiteRetrySeguroNoProximoCiclo() {
        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(2026, 11, 28, 8, 30, 0, 0, DailyReportService.SAO_PAULO_ZONE).toInstant(),
                DailyReportService.SAO_PAULO_ZONE);
        DailyReportService service = new DailyReportService(repository, fixedClock);

        // Primeira tentativa falha (ex.: TelegramApiException)
        boolean firstAttempt = service.sendDailyReportIfPending(CHAT_ID, TODAY, () -> false);
        assertFalse(firstAttempt);
        assertEquals(DailyReportStatus.FAILED, dbTable.get(CHAT_ID + ":" + TODAY).getStatus());

        // Segunda tentativa consegue enviar
        AtomicInteger sendCalls = new AtomicInteger(0);
        boolean secondAttempt = service.sendDailyReportIfPending(CHAT_ID, TODAY, () -> {
            sendCalls.incrementAndGet();
            return true;
        });
        assertTrue(secondAttempt);
        assertEquals(1, sendCalls.get());
        assertEquals(DailyReportStatus.SENT, dbTable.get(CHAT_ID + ":" + TODAY).getStatus());

        // Terceira tentativa no mesmo dia não reenvia
        boolean thirdAttempt = service.sendDailyReportIfPending(CHAT_ID, TODAY, () -> {
            sendCalls.incrementAndGet();
            return true;
        });
        assertFalse(thirdAttempt);
        assertEquals(1, sendCalls.get());
    }

    @Test
    void catchUpSoRodaAPartirDasSeteHorasDeSaoPaulo() {
        Instant beforeSeven = ZonedDateTime.of(2026, 11, 28, 6, 59, 59, 0, DailyReportService.SAO_PAULO_ZONE).toInstant();
        DailyReportService earlyService = new DailyReportService(repository, Clock.fixed(beforeSeven, DailyReportService.SAO_PAULO_ZONE));
        assertFalse(earlyService.shouldRunCatchUpNow());

        Instant atSeven = ZonedDateTime.of(2026, 11, 28, 7, 0, 0, 0, DailyReportService.SAO_PAULO_ZONE).toInstant();
        DailyReportService onTimeService = new DailyReportService(repository, Clock.fixed(atSeven, DailyReportService.SAO_PAULO_ZONE));
        assertTrue(onTimeService.shouldRunCatchUpNow());

        Instant afternoon = ZonedDateTime.of(2026, 11, 28, 14, 15, 0, 0, DailyReportService.SAO_PAULO_ZONE).toInstant();
        DailyReportService lateService = new DailyReportService(repository, Clock.fixed(afternoon, DailyReportService.SAO_PAULO_ZONE));
        assertTrue(lateService.shouldRunCatchUpNow());
    }
}
