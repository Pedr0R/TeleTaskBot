package pedro.TeleTaskBot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.ScheduledItemType;
import pedro.TeleTaskBot.model.TaskEventAction;
import pedro.TeleTaskBot.model.TaskEventHistory;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.repository.EventRepository;
import pedro.TeleTaskBot.repository.TaskEventHistoryRepository;
import pedro.TeleTaskBot.repository.TaskRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

@Service
public class TaskEventHistoryService {

    private static final Logger log = LoggerFactory.getLogger(TaskEventHistoryService.class);
    public static final int DEFAULT_HISTORY_DAYS = 7;
    private static final int MAX_HISTORY_DAYS = 365;

    private final TaskEventHistoryRepository historyRepository;
    private final TaskRepository taskRepository;
    private final EventRepository eventRepository;
    private final Clock clock;

    @Autowired
    public TaskEventHistoryService(TaskEventHistoryRepository historyRepository,
                                   TaskRepository taskRepository,
                                   EventRepository eventRepository) {
        this(historyRepository, taskRepository, eventRepository, Clock.system(DailyReportService.SAO_PAULO_ZONE));
    }

    TaskEventHistoryService(TaskEventHistoryRepository historyRepository,
                            TaskRepository taskRepository,
                            EventRepository eventRepository,
                            Clock clock) {
        this.historyRepository = historyRepository;
        this.taskRepository = taskRepository;
        this.eventRepository = eventRepository;
        this.clock = clock;
    }

    public void recordLifecycleEvent(long chatId,
                                     ScheduledItemType itemType,
                                     long itemId,
                                     String descriptionSnapshot,
                                     TaskEventAction action,
                                     String notes) {
        String nowIso = clock.instant().truncatedTo(ChronoUnit.SECONDS).toString();
        String safeDescription = descriptionSnapshot != null ? descriptionSnapshot : "";
        String safeNotes = (notes != null && !notes.isBlank()) ? notes.trim() : null;

        historyRepository.insertOrIgnore(
                chatId,
                itemType.name(),
                itemId,
                safeDescription,
                action.name(),
                nowIso,
                safeNotes,
                null
        );
        log.debug("Evento registrado no histórico: chatId={}, type={}, itemId={}, action={}",
                chatId, itemType, itemId, action);
    }

    public ItemActionResult markCompleted(long chatId, ScheduledItemType itemType, long itemId) {
        return recordDailyItemAction(chatId, itemType, itemId, TaskEventAction.COMPLETED, null);
    }

    public ItemActionResult markSkipped(long chatId, ScheduledItemType itemType, long itemId, String reason) {
        return recordDailyItemAction(chatId, itemType, itemId, TaskEventAction.SKIPPED, reason);
    }

    private ItemActionResult recordDailyItemAction(long chatId,
                                                   ScheduledItemType itemType,
                                                   long itemId,
                                                   TaskEventAction action,
                                                   String notes) {
        Optional<String> descriptionOpt = findOwnedDescription(chatId, itemType, itemId);
        if (descriptionOpt.isEmpty()) {
            return new ItemActionResult(ItemActionStatus.NOT_FOUND, null);
        }

        LocalDate today = clock.instant().atZone(DailyReportService.SAO_PAULO_ZONE).toLocalDate();
        String idempotencyKey = buildDailyIdempotencyKey(chatId, itemType, itemId, action, today);
        String nowIso = clock.instant().truncatedTo(ChronoUnit.SECONDS).toString();
        String safeNotes = (notes != null && !notes.isBlank()) ? notes.trim() : null;
        String description = descriptionOpt.get();

        int inserted = historyRepository.insertOrIgnore(
                chatId,
                itemType.name(),
                itemId,
                description,
                action.name(),
                nowIso,
                safeNotes,
                idempotencyKey
        );

        if (inserted == 0) {
            log.debug("Ação duplicada ignorada via idempotency_key={}", idempotencyKey);
            return new ItemActionResult(ItemActionStatus.ALREADY_RECORDED, description);
        }

        log.info("Ação {} registrada para chatId={}, type={}, itemId={}", action, chatId, itemType, itemId);
        return new ItemActionResult(ItemActionStatus.RECORDED, description);
    }

    public List<TaskEventHistory> getRecentHistory(long chatId, int days) {
        int safeDays = Math.max(1, Math.min(days, MAX_HISTORY_DAYS));
        String sinceIso = clock.instant()
                .minus(Duration.ofDays(safeDays))
                .truncatedTo(ChronoUnit.SECONDS)
                .toString();
        return historyRepository.findByChatIdAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(chatId, sinceIso);
    }

    private Optional<String> findOwnedDescription(long chatId, ScheduledItemType itemType, long itemId) {
        return switch (itemType) {
            case ROUTINE -> taskRepository.findByIdAndUserChatId(itemId, chatId)
                    .map(TaskModel::getDescription);
            case AGENDA -> eventRepository.findByIdAndUserChatId(itemId, chatId)
                    .map(EventModel::getDescription);
        };
    }

    public static String buildDailyIdempotencyKey(long chatId,
                                                  ScheduledItemType itemType,
                                                  long itemId,
                                                  TaskEventAction action,
                                                  LocalDate date) {
        return chatId + ":" + itemType.name() + ":" + itemId + ":" + action.name() + ":" + date;
    }

    public enum ItemActionStatus {
        RECORDED,
        ALREADY_RECORDED,
        NOT_FOUND
    }

    public record ItemActionResult(ItemActionStatus status, String descriptionSnapshot) {
    }
}
