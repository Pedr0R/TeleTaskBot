package pedro.TeleTaskBot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pedro.TeleTaskBot.model.DailyReportStatus;
import pedro.TeleTaskBot.repository.DailyReportLogRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.function.BooleanSupplier;

@Service
public class DailyReportService {

    private static final Logger log = LoggerFactory.getLogger(DailyReportService.class);
    public static final ZoneId SAO_PAULO_ZONE = ZoneId.of("America/Sao_Paulo");
    public static final LocalTime MORNING_REPORT_TIME = LocalTime.of(7, 0);
    private static final Duration STALE_CLAIM_TTL = Duration.ofMinutes(5);

    private final DailyReportLogRepository dailyReportLogRepository;
    private final Clock clock;

    @Autowired
    public DailyReportService(DailyReportLogRepository dailyReportLogRepository) {
        this(dailyReportLogRepository, Clock.system(SAO_PAULO_ZONE));
    }

    DailyReportService(DailyReportLogRepository dailyReportLogRepository, Clock clock) {
        this.dailyReportLogRepository = dailyReportLogRepository;
        this.clock = clock;
    }

    public LocalDate todayInSaoPaulo() {
        return clock.instant().atZone(SAO_PAULO_ZONE).toLocalDate();
    }

    public boolean shouldRunCatchUpNow() {
        ZonedDateTime now = clock.instant().atZone(SAO_PAULO_ZONE);
        return !now.toLocalTime().isBefore(MORNING_REPORT_TIME);
    }

    /**
     * Realiza claim atômico no banco para garantir no máximo 1 envio por (chatId, reportDate).
     * Em caso de falha no envio, marca o registro como FAILED para permitir retry seguro.
     */
    public boolean sendDailyReportIfPending(long chatId, LocalDate reportDate, BooleanSupplier sender) {
        String dateStr = reportDate.toString();
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        String nowIso = now.toString();
        String staleThreshold = now.minus(STALE_CLAIM_TTL).toString();

        int claimed = dailyReportLogRepository.claimNew(chatId, dateStr, nowIso);
        if (claimed == 0) {
            claimed = dailyReportLogRepository.reclaimFailedOrStale(chatId, dateStr, nowIso, staleThreshold);
        }

        if (claimed == 0) {
            log.debug("Relatório diário já enviado ou em andamento para chatId={} em {}.", chatId, dateStr);
            return false;
        }

        boolean sent = false;
        try {
            sent = sender.getAsBoolean();
        } catch (RuntimeException e) {
            log.error("Exceção ao enviar relatório diário para chatId={} em {}.", chatId, dateStr, e);
        }

        String finishedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS).toString();
        if (sent) {
            dailyReportLogRepository.updateStatus(chatId, dateStr, DailyReportStatus.SENT.name(), finishedAt);
            log.info("Relatório diário marcado como SENT para chatId={} em {}.", chatId, dateStr);
            return true;
        }

        dailyReportLogRepository.updateStatus(chatId, dateStr, DailyReportStatus.FAILED.name(), finishedAt);
        log.warn("Falha no envio do relatório diário para chatId={} em {}; marcado como FAILED para retry.", chatId, dateStr);
        return false;
    }
}
