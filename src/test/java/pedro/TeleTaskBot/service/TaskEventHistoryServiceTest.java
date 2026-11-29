package pedro.TeleTaskBot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.ScheduledItemType;
import pedro.TeleTaskBot.model.TaskEventAction;
import pedro.TeleTaskBot.model.TaskEventHistory;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.repository.EventRepository;
import pedro.TeleTaskBot.repository.TaskEventHistoryRepository;
import pedro.TeleTaskBot.repository.TaskRepository;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskEventHistoryServiceTest {

    private static final long USER_A_CHAT_ID = 2001L;
    private static final long USER_B_CHAT_ID = 2002L;

    @Mock
    private TaskEventHistoryRepository historyRepository;
    @Mock
    private TaskRepository taskRepository;
    @Mock
    private EventRepository eventRepository;

    private List<TaskEventHistory> storedEvents;
    private Set<String> idempotencyKeys;
    private TaskEventHistoryService service;

    @BeforeEach
    void setUp() {
        storedEvents = Collections.synchronizedList(new ArrayList<>());
        idempotencyKeys = ConcurrentHashMap.newKeySet();

        lenient().when(historyRepository.insertOrIgnore(
                anyLong(), anyString(), anyLong(), anyString(), anyString(), anyString(), nullable(String.class), nullable(String.class)
        )).thenAnswer(inv -> {
            long chatId = inv.getArgument(0);
            ScheduledItemType type = ScheduledItemType.valueOf(inv.getArgument(1));
            long itemId = inv.getArgument(2);
            String desc = inv.getArgument(3);
            TaskEventAction action = TaskEventAction.valueOf(inv.getArgument(4));
            String occurredAt = inv.getArgument(5);
            String notes = inv.getArgument(6);
            String key = inv.getArgument(7);

            if (key != null && !idempotencyKeys.add(key)) {
                return 0;
            }
            storedEvents.add(new TaskEventHistory(chatId, type, itemId, desc, action, occurredAt, notes, key));
            return 1;
        });

        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(2026, 11, 28, 10, 0, 0, 0, DailyReportService.SAO_PAULO_ZONE).toInstant(),
                DailyReportService.SAO_PAULO_ZONE);
        service = new TaskEventHistoryService(historyRepository, taskRepository, eventRepository, fixedClock);
    }

    @Test
    void doneDuplicadoNoMesmoDiaNaoDuplicaRegistroNoHistorico() {
        TaskModel task = new TaskModel("08:00", "Academia", "SATURDAY");
        when(taskRepository.findByIdAndUserChatId(3L, USER_A_CHAT_ID)).thenReturn(Optional.of(task));

        TaskEventHistoryService.ItemActionResult first =
                service.markCompleted(USER_A_CHAT_ID, ScheduledItemType.ROUTINE, 3L);
        TaskEventHistoryService.ItemActionResult second =
                service.markCompleted(USER_A_CHAT_ID, ScheduledItemType.ROUTINE, 3L);

        assertEquals(TaskEventHistoryService.ItemActionStatus.RECORDED, first.status());
        assertEquals("Academia", first.descriptionSnapshot());
        assertEquals(TaskEventHistoryService.ItemActionStatus.ALREADY_RECORDED, second.status());
        assertEquals(1, storedEvents.size(), "Dois /done no mesmo dia não devem duplicar o evento");
        assertEquals(TaskEventAction.COMPLETED, storedEvents.get(0).getAction());
    }

    @Test
    void skipRegistraMotivoENaoPermiteMarcarItemDeOutroUsuario() {
        EventModel eventOfA = new EventModel("2026-11-28", "15:00", "Dentista");
        when(eventRepository.findByIdAndUserChatId(5L, USER_A_CHAT_ID)).thenReturn(Optional.of(eventOfA));
        when(eventRepository.findByIdAndUserChatId(5L, USER_B_CHAT_ID)).thenReturn(Optional.empty());

        TaskEventHistoryService.ItemActionResult denied =
                service.markSkipped(USER_B_CHAT_ID, ScheduledItemType.AGENDA, 5L, "Sem tempo");
        assertEquals(TaskEventHistoryService.ItemActionStatus.NOT_FOUND, denied.status());
        assertTrue(storedEvents.isEmpty());

        TaskEventHistoryService.ItemActionResult recorded =
                service.markSkipped(USER_A_CHAT_ID, ScheduledItemType.AGENDA, 5L, "Chuva forte");
        assertEquals(TaskEventHistoryService.ItemActionStatus.RECORDED, recorded.status());
        assertEquals(1, storedEvents.size());
        assertEquals(TaskEventAction.SKIPPED, storedEvents.get(0).getAction());
        assertEquals("Chuva forte", storedEvents.get(0).getNotes());
    }
}
