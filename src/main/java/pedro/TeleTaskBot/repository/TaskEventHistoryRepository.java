package pedro.TeleTaskBot.repository;

import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import pedro.TeleTaskBot.model.TaskEventHistory;

import java.util.List;

@Repository
public interface TaskEventHistoryRepository extends JpaRepository<TaskEventHistory, Long> {

    List<TaskEventHistory> findByChatIdAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(long chatId, String sinceIso);

    List<TaskEventHistory> findByChatIdOrderByOccurredAtDesc(long chatId);

    boolean existsByIdempotencyKey(String idempotencyKey);

    @Modifying
    @Transactional
    @Query(value = """
            INSERT OR IGNORE INTO task_event_history
            (chat_id, item_type, item_id, description_snapshot, action, occurred_at, notes, idempotency_key)
            VALUES (:chatId, :itemType, :itemId, :descriptionSnapshot, :action, :occurredAt, :notes, :idempotencyKey)
            """, nativeQuery = true)
    int insertOrIgnore(
            @Param("chatId") long chatId,
            @Param("itemType") String itemType,
            @Param("itemId") long itemId,
            @Param("descriptionSnapshot") String descriptionSnapshot,
            @Param("action") String action,
            @Param("occurredAt") String occurredAt,
            @Param("notes") String notes,
            @Param("idempotencyKey") String idempotencyKey);
}
