package pedro.TeleTaskBot.repository;

import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import pedro.TeleTaskBot.model.DailyReportLog;

import java.util.Optional;

@Repository
public interface DailyReportLogRepository extends JpaRepository<DailyReportLog, Long> {

    Optional<DailyReportLog> findByChatIdAndReportDate(long chatId, String reportDate);

    @Modifying
    @Transactional
    @Query(value = """
            INSERT OR IGNORE INTO daily_report_log (chat_id, report_date, status, updated_at)
            VALUES (:chatId, :reportDate, 'CLAIMED', :updatedAt)
            """, nativeQuery = true)
    int claimNew(
            @Param("chatId") long chatId,
            @Param("reportDate") String reportDate,
            @Param("updatedAt") String updatedAt);

    @Modifying
    @Transactional
    @Query(value = """
            UPDATE daily_report_log
            SET status = 'CLAIMED', updated_at = :updatedAt
            WHERE chat_id = :chatId
              AND report_date = :reportDate
              AND (status = 'FAILED' OR (status = 'CLAIMED' AND updated_at < :staleThreshold))
            """, nativeQuery = true)
    int reclaimFailedOrStale(
            @Param("chatId") long chatId,
            @Param("reportDate") String reportDate,
            @Param("updatedAt") String updatedAt,
            @Param("staleThreshold") String staleThreshold);

    @Modifying
    @Transactional
    @Query(value = """
            UPDATE daily_report_log
            SET status = :status, updated_at = :updatedAt
            WHERE chat_id = :chatId AND report_date = :reportDate
            """, nativeQuery = true)
    int updateStatus(
            @Param("chatId") long chatId,
            @Param("reportDate") String reportDate,
            @Param("status") String status,
            @Param("updatedAt") String updatedAt);
}
