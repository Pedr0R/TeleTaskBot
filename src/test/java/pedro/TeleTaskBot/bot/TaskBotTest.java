package pedro.TeleTaskBot.bot;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.chat.Chat;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import pedro.TeleTaskBot.model.ApprovalStatus;
import pedro.TeleTaskBot.model.ScheduledItemType;
import pedro.TeleTaskBot.model.TaskEventAction;
import pedro.TeleTaskBot.model.TaskEventHistory;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.model.UserRole;
import pedro.TeleTaskBot.service.DailyReportService;
import pedro.TeleTaskBot.service.RoutineService;
import pedro.TeleTaskBot.service.TaskEventHistoryService;
import pedro.TeleTaskBot.service.UserAccessService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskBotTest {

    private static final long MASTER_CHAT_ID = 1000L;
    private static final long USER_A_CHAT_ID = 2001L;

    @Mock
    private RoutineService routineService;
    @Mock
    private UserAccessService userAccessService;
    @Mock
    private DailyReportService dailyReportService;
    @Mock
    private TaskEventHistoryService taskEventHistoryService;
    @Mock
    private TelegramClient telegramClient;

    private TaskBot taskBot;

    @BeforeEach
    void setUp() {
        taskBot = new TaskBot(routineService, userAccessService, dailyReportService,
                taskEventHistoryService, "test-token", telegramClient);
    }

    private Update buildUpdate(long chatId, String firstName, String username, String text) {
        User from = new User(chatId, firstName, false);
        from.setUserName(username);

        Chat chat = new Chat(chatId, "private");
        Message message = new Message();
        message.setChat(chat);
        message.setFrom(from);
        message.setText(text);

        Update update = new Update();
        update.setMessage(message);
        return update;
    }

    @Test
    void novoUsuarioDesconhecidoRecebeAvisoPendingEMasterEhNotificado() throws Exception {
        UserModel pendingUser = new UserModel(USER_A_CHAT_ID, "Alice (@alice)", UserRole.USER, ApprovalStatus.PENDING);
        UserModel masterUser = new UserModel(MASTER_CHAT_ID, "Master", UserRole.MASTER, ApprovalStatus.APPROVED);

        when(userAccessService.checkOrRegisterUser(USER_A_CHAT_ID, "Alice (@alice)"))
                .thenReturn(new UserAccessService.AccessCheckResult(pendingUser, true, false));
        when(userAccessService.isMasterConfigured()).thenReturn(true);
        when(userAccessService.getMasterUsers()).thenReturn(List.of(masterUser));

        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", "alice", "/start"));

        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(telegramClient, times(2)).execute(captor.capture());

        List<SendMessage> sent = captor.getAllValues();
        assertEquals(String.valueOf(USER_A_CHAT_ID), sent.get(0).getChatId());
        assertTrue(sent.get(0).getText().contains("aguardando aprovação"));

        assertEquals(String.valueOf(MASTER_CHAT_ID), sent.get(1).getChatId());
        assertTrue(sent.get(1).getText().contains(String.valueOf(USER_A_CHAT_ID)));
        assertTrue(sent.get(1).getText().contains("Alice (@alice)"));
    }

    @Test
    void masterAprovaUsuarioENotificaAprovado() throws Exception {
        UserModel masterUser = new UserModel(MASTER_CHAT_ID, "Master", UserRole.MASTER, ApprovalStatus.APPROVED);
        UserModel approvedUser = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);

        when(userAccessService.checkOrRegisterUser(MASTER_CHAT_ID, "Pedro"))
                .thenReturn(new UserAccessService.AccessCheckResult(masterUser, false, true));
        when(userAccessService.isMaster(MASTER_CHAT_ID)).thenReturn(true);
        when(userAccessService.approveUser(MASTER_CHAT_ID, USER_A_CHAT_ID))
                .thenReturn(new UserAccessService.AdminActionResult(
                        UserAccessService.AdminActionStatus.SUCCESS, approvedUser, "✅ Usuário Alice aprovado!"));

        taskBot.consume(buildUpdate(MASTER_CHAT_ID, "Pedro", null, "/aprovar " + USER_A_CHAT_ID));

        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(telegramClient, times(2)).execute(captor.capture());

        List<SendMessage> sent = captor.getAllValues();
        assertEquals(String.valueOf(MASTER_CHAT_ID), sent.get(0).getChatId());
        assertTrue(sent.get(0).getText().contains("aprovado"));

        assertEquals(String.valueOf(USER_A_CHAT_ID), sent.get(1).getChatId());
        assertTrue(sent.get(1).getText().contains("aprovado"));
    }

    @Test
    void usuarioComumNaoConsegueExecutarComandosDoMaster() throws Exception {
        UserModel normalUser = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);
        when(userAccessService.checkOrRegisterUser(USER_A_CHAT_ID, "Alice"))
                .thenReturn(new UserAccessService.AccessCheckResult(normalUser, false, true));
        when(userAccessService.isMaster(USER_A_CHAT_ID)).thenReturn(false);

        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/usuarios"));

        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(telegramClient, times(1)).execute(captor.capture());
        assertTrue(captor.getValue().getText().contains("MASTER"));
        verify(userAccessService, never()).listAllUsers(anyLong());
    }

    @Test
    void handleDelRotinaUsaChatIdDaMensagemETrataIdInvalidoEOwnership() throws Exception {
        UserModel normalUser = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);
        when(userAccessService.checkOrRegisterUser(USER_A_CHAT_ID, "Alice"))
                .thenReturn(new UserAccessService.AccessCheckResult(normalUser, false, true));

        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/delrotina abc"));

        when(routineService.removeWeeklyTask(USER_A_CHAT_ID, 99L)).thenReturn(false);
        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/delrotina 99"));

        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(telegramClient, times(2)).execute(captor.capture());

        assertEquals(String.valueOf(USER_A_CHAT_ID), captor.getAllValues().get(0).getChatId());
        assertTrue(captor.getAllValues().get(0).getText().contains("ID inválido"));

        assertEquals(String.valueOf(USER_A_CHAT_ID), captor.getAllValues().get(1).getChatId());
        assertTrue(captor.getAllValues().get(1).getText().contains("não tem permissão"));
        verify(routineService, times(1)).removeWeeklyTask(USER_A_CHAT_ID, 99L);
    }

    @Test
    void handleAddRotinaValidaDiaInvalidoEEnviaConfirmacaoQuandoValido() throws Exception {
        UserModel normalUser = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);
        when(userAccessService.checkOrRegisterUser(USER_A_CHAT_ID, "Alice"))
                .thenReturn(new UserAccessService.AccessCheckResult(normalUser, false, true));

        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/addrotina feriado 09:00 Estudar"));
        verify(routineService, never()).addWeeklyTask(anyLong(), any(), any(), any());

        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/addrotina segunda 09:00 Estudar"));
        verify(routineService, times(1)).addWeeklyTask(USER_A_CHAT_ID, "09:00", "Estudar", "MONDAY");

        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(telegramClient, times(2)).execute(captor.capture());

        assertTrue(captor.getAllValues().get(0).getText().contains("Dia da semana inválido"));
        assertTrue(captor.getAllValues().get(1).getText().contains("Tarefa adicionada"));
    }

    @Test
    void comandosDoneSkipEHistoricoExigemTipoExplicitoERegistramCorretamente() throws Exception {
        UserModel normalUser = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);
        when(userAccessService.checkOrRegisterUser(USER_A_CHAT_ID, "Alice"))
                .thenReturn(new UserAccessService.AccessCheckResult(normalUser, false, true));

        // 1. /done sem tipo explícito -> orienta uso correto (Opção B)
        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/done 1"));

        // 2. /done rotina 1 -> sucesso
        when(taskEventHistoryService.markCompleted(USER_A_CHAT_ID, ScheduledItemType.ROUTINE, 1L))
                .thenReturn(new TaskEventHistoryService.ItemActionResult(
                        TaskEventHistoryService.ItemActionStatus.RECORDED, "Academia"));
        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/done rotina 1"));

        // 3. /skip agenda 2 chuva forte -> sucesso com motivo
        when(taskEventHistoryService.markSkipped(USER_A_CHAT_ID, ScheduledItemType.AGENDA, 2L, "chuva forte"))
                .thenReturn(new TaskEventHistoryService.ItemActionResult(
                        TaskEventHistoryService.ItemActionStatus.RECORDED, "Dentista"));
        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/skip agenda 2 chuva forte"));

        // 4. /historico 7 -> exibe eventos formatados
        when(taskEventHistoryService.getRecentHistory(USER_A_CHAT_ID, 7)).thenReturn(List.of(
                new TaskEventHistory(USER_A_CHAT_ID, ScheduledItemType.ROUTINE, 1L, "Academia",
                        TaskEventAction.COMPLETED, "2026-11-28T13:00:00Z", null, "k1")
        ));
        taskBot.consume(buildUpdate(USER_A_CHAT_ID, "Alice", null, "/historico 7"));

        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(telegramClient, times(4)).execute(captor.capture());

        List<SendMessage> sent = captor.getAllValues();
        assertTrue(sent.get(0).getText().contains("/done rotina 1"));
        assertTrue(sent.get(1).getText().contains("Concluído: Academia"));
        assertTrue(sent.get(2).getText().contains("Pulado: Dentista (Motivo: chuva forte)"));
        assertTrue(sent.get(3).getText().contains("COMPLETED"));
        assertTrue(sent.get(3).getText().contains("Academia"));
    }
}
