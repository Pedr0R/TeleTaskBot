package pedro.TeleTaskBot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pedro.TeleTaskBot.model.ApprovalStatus;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.ScheduledItemType;
import pedro.TeleTaskBot.model.TaskEventAction;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.model.UserRole;
import pedro.TeleTaskBot.repository.EventRepository;
import pedro.TeleTaskBot.repository.TaskRepository;
import pedro.TeleTaskBot.repository.UserRepository;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoutineServiceTest {

    private static final long USER_A_CHAT_ID = 2001L;
    private static final long USER_B_CHAT_ID = 2002L;

    @Mock
    private UserRepository userRepository;
    @Mock
    private TaskRepository taskRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private TaskEventHistoryService taskEventHistoryService;

    private RoutineService routineService;

    @BeforeEach
    void setUp() {
        routineService = new RoutineService(userRepository, taskRepository, eventRepository, taskEventHistoryService);
    }

    @Test
    void usuarioNaoPodeRemoverTarefaDeOutroUsuario() {
        UserModel userA = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);
        TaskModel taskOfA = new TaskModel("08:00", "Academia", "MONDAY");
        taskOfA.setUser(userA);

        when(taskRepository.findByIdAndUserChatId(10L, USER_B_CHAT_ID)).thenReturn(Optional.empty());
        when(taskRepository.findByIdAndUserChatId(10L, USER_A_CHAT_ID)).thenReturn(Optional.of(taskOfA));

        assertFalse(routineService.removeWeeklyTask(USER_B_CHAT_ID, 10L));
        verify(taskRepository, never()).delete(any());
        verify(taskEventHistoryService, never()).recordLifecycleEvent(
                anyLong(), any(), anyLong(), any(), any(), any());

        assertTrue(routineService.removeWeeklyTask(USER_A_CHAT_ID, 10L));
        verify(taskRepository, times(1)).delete(taskOfA);
        verify(taskEventHistoryService, times(1)).recordLifecycleEvent(
                USER_A_CHAT_ID, ScheduledItemType.ROUTINE, 10L, "Academia", TaskEventAction.DELETED, null);
    }

    @Test
    void usuarioNaoPodeRemoverEventoDeOutroUsuario() {
        UserModel userA = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);
        EventModel eventOfA = new EventModel("2026-12-01", "15:00", "Dentista");
        eventOfA.setUser(userA);

        when(eventRepository.findByIdAndUserChatId(20L, USER_B_CHAT_ID)).thenReturn(Optional.empty());
        when(eventRepository.findByIdAndUserChatId(20L, USER_A_CHAT_ID)).thenReturn(Optional.of(eventOfA));

        assertFalse(routineService.removeEvent(USER_B_CHAT_ID, 20L));
        verify(eventRepository, never()).delete(any());

        assertTrue(routineService.removeEvent(USER_A_CHAT_ID, 20L));
        verify(eventRepository, times(1)).delete(eventOfA);
        verify(taskEventHistoryService, times(1)).recordLifecycleEvent(
                USER_A_CHAT_ID, ScheduledItemType.AGENDA, 20L, "Dentista", TaskEventAction.DELETED, null);
    }

    @Test
    void criarTarefaEEventoGravaCreatedNoHistorico() {
        UserModel userA = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);
        when(userRepository.findByChatId(USER_A_CHAT_ID)).thenReturn(Optional.of(userA));
        when(taskRepository.save(any(TaskModel.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventRepository.save(any(EventModel.class))).thenAnswer(inv -> {
            EventModel ev = inv.getArgument(0);
            ev.setId(42L);
            return ev;
        });

        routineService.addWeeklyTask(USER_A_CHAT_ID, "09:00", "Estudar", "MONDAY");
        routineService.addEvent(USER_A_CHAT_ID, "2026-12-01", "14:00", "Reunião");

        verify(taskEventHistoryService, times(1)).recordLifecycleEvent(
                USER_A_CHAT_ID, ScheduledItemType.ROUTINE, 0L, "Estudar", TaskEventAction.CREATED, null);
        verify(taskEventHistoryService, times(1)).recordLifecycleEvent(
                USER_A_CHAT_ID, ScheduledItemType.AGENDA, 42L, "Reunião", TaskEventAction.CREATED, null);
    }
}
