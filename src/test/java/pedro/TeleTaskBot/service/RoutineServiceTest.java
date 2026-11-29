package pedro.TeleTaskBot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pedro.TeleTaskBot.model.ApprovalStatus;
import pedro.TeleTaskBot.model.EventModel;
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

    private RoutineService routineService;

    @BeforeEach
    void setUp() {
        routineService = new RoutineService(userRepository, taskRepository, eventRepository);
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

        assertTrue(routineService.removeWeeklyTask(USER_A_CHAT_ID, 10L));
        verify(taskRepository, times(1)).delete(taskOfA);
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
    }
}
