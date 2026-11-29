package pedro.TeleTaskBot.bot;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;
import org.telegram.telegrambots.longpolling.util.LongPollingSingleThreadUpdateConsumer;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import pedro.TeleTaskBot.model.ApprovalStatus;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.ScheduledItem;
import pedro.TeleTaskBot.model.ScheduledItemType;
import pedro.TeleTaskBot.model.TaskEventHistory;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.service.DailyReportService;
import pedro.TeleTaskBot.service.RoutineService;
import pedro.TeleTaskBot.service.TaskEventHistoryService;
import pedro.TeleTaskBot.service.UserAccessService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

@Component
public class TaskBot implements SpringLongPollingBot, LongPollingSingleThreadUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(TaskBot.class);
    private static final DateTimeFormatter HISTORY_TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final int MAX_HISTORY_ITEMS_DISPLAY = 30;

    private final TelegramClient telegramClient;
    private final RoutineService routineService;
    private final UserAccessService userAccessService;
    private final DailyReportService dailyReportService;
    private final TaskEventHistoryService taskEventHistoryService;
    private final String botToken;

    @Autowired
    public TaskBot(RoutineService routineService,
                   UserAccessService userAccessService,
                   DailyReportService dailyReportService,
                   TaskEventHistoryService taskEventHistoryService,
                   @Value("${telegram.bot.token}") String botToken) {
        this(routineService, userAccessService, dailyReportService, taskEventHistoryService,
                botToken, new OkHttpTelegramClient(botToken));
    }

    TaskBot(RoutineService routineService,
            UserAccessService userAccessService,
            DailyReportService dailyReportService,
            TaskEventHistoryService taskEventHistoryService,
            String botToken,
            TelegramClient telegramClient) {
        this.routineService = routineService;
        this.userAccessService = userAccessService;
        this.dailyReportService = dailyReportService;
        this.taskEventHistoryService = taskEventHistoryService;
        this.botToken = botToken;
        this.telegramClient = telegramClient;
    }

    @Override
    public String getBotToken() {
        return botToken;
    }

    @Override
    public LongPollingUpdateConsumer getUpdatesConsumer() {
        return this;
    }

    @Override
    public void consume(Update update) {
        if (!update.hasMessage() || !update.getMessage().hasText()) {
            return;
        }

        String messageText = update.getMessage().getText().trim();
        long chatId = update.getMessage().getChatId();
        String displayName = extractDisplayName(update.getMessage().getFrom());

        UserAccessService.AccessCheckResult access = userAccessService.checkOrRegisterUser(chatId, displayName);
        if (!access.accessAllowed()) {
            handleUnauthorizedAccess(chatId, access);
            return;
        }

        String[] parts = messageText.split("\\s+", 4);
        String command = normalizeCommand(parts[0]);

        switch (command) {
            case "/start", "/help", "/ajuda" -> sendHelp(chatId, access.user().isMaster());
            case "/hoje", "/today" -> sendHTML(chatId, getDailyReportMessage(dailyReportService.todayInSaoPaulo(), chatId));
            case "/rotina", "/routine" -> sendWeeklyRoutine(chatId);
            case "/agenda", "/schedule" -> sendSpecificTasks(chatId);
            case "/addrotina" -> handleAddRotina(chatId, parts);
            case "/addagenda" -> handleAddAgenda(chatId, parts);
            case "/delrotina" -> handleDelRotina(chatId, parts);
            case "/delagenda" -> handleDelAgenda(chatId, parts);
            case "/done" -> handleDone(chatId, parts);
            case "/skip" -> handleSkip(chatId, parts);
            case "/historico", "/history" -> handleHistory(chatId, parts);
            case "/usuarios" -> handleListUsers(chatId);
            case "/aprovar" -> handleApproveUser(chatId, parts);
            case "/bloquear" -> handleBlockUser(chatId, parts);
            default -> sendText(chatId, "Comando não reconhecido. Digite /ajuda para ver os comandos disponíveis.");
        }
    }

    private void handleUnauthorizedAccess(long chatId, UserAccessService.AccessCheckResult access) {
        if (!userAccessService.isMasterConfigured()) {
            log.warn("Acesso bloqueado (fail-safe): TELEGRAM_MASTER_CHAT_ID não configurado. chatId={}", chatId);
            sendText(chatId, "🚫 Acesso bloqueado: o administrador do bot ainda não foi configurado.");
            return;
        }

        ApprovalStatus status = access.user().getStatus();
        if (status == ApprovalStatus.BLOCKED) {
            log.info("Interação recusada para usuário bloqueado chatId={}.", chatId);
            sendText(chatId, "🚫 Seu acesso ao bot foi bloqueado.");
            return;
        }

        sendText(chatId, "⏳ Seu acesso está aguardando aprovação do administrador.");
        if (access.newlyCreated()) {
            notifyMastersOfNewRequest(access.user());
        }
    }

    private void notifyMastersOfNewRequest(UserModel pendingUser) {
        List<UserModel> masters = userAccessService.getMasterUsers();
        if (masters.isEmpty()) {
            log.warn("Nenhum usuário MASTER aprovado encontrado para notificar sobre chatId={}.", pendingUser.getChatId());
            return;
        }

        String notification = "🔔 <b>Nova solicitação de acesso</b>\n\n"
                + "👤 <b>Usuário:</b> " + escapeHtml(pendingUser.getDisplayName()) + "\n"
                + "🆔 <b>Chat ID:</b> <code>" + pendingUser.getChatId() + "</code>\n\n"
                + "Use <code>/aprovar " + pendingUser.getChatId() + "</code> ou <code>/bloquear " + pendingUser.getChatId() + "</code>.";

        for (UserModel master : masters) {
            sendHTML(master.getChatId(), notification);
        }
    }

    @Scheduled(cron = "0 0 7 * * *", zone = "America/Sao_Paulo")
    public void sendScheduledMorningReport() {
        dispatchPendingDailyReports(dailyReportService.todayInSaoPaulo(), "agendamento 07:00");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void runStartupCatchUpReport() {
        if (!dailyReportService.shouldRunCatchUpNow()) {
            log.info("Startup antes das 07:00 (America/Sao_Paulo); catch-up do relatório matinal não necessário.");
            return;
        }
        dispatchPendingDailyReports(dailyReportService.todayInSaoPaulo(), "catch-up no startup");
    }

    private void dispatchPendingDailyReports(LocalDate today, String trigger) {
        List<UserModel> approvedUsers = userAccessService.getApprovedUsers();
        if (approvedUsers.isEmpty()) {
            log.warn("Relatório diário ({}) ignorado: nenhum usuário aprovado encontrado.", trigger);
            return;
        }

        log.info("Executando envio de relatório diário ({}) para {} usuário(s) aprovado(s).", trigger, approvedUsers.size());
        for (UserModel user : approvedUsers) {
            long chatId = user.getChatId();
            dailyReportService.sendDailyReportIfPending(
                    chatId,
                    today,
                    () -> sendHTML(chatId, getDailyReportMessage(today, chatId))
            );
        }
    }

    private void handleDone(long chatId, String[] parts) {
        if (parts.length < 3) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /done rotina 1 ou /done agenda 1");
            return;
        }

        ScheduledItemType itemType = parseItemType(parts[1]);
        if (itemType == null) {
            sendText(chatId, "⚠️ Tipo inválido! Use 'rotina' ou 'agenda' (ex: /done rotina 1).");
            return;
        }

        long itemId;
        try {
            itemId = Long.parseLong(parts[2].trim());
        } catch (NumberFormatException e) {
            sendText(chatId, "⚠️ ID inválido! Informe um número válido (ex: /done rotina 1).");
            return;
        }

        TaskEventHistoryService.ItemActionResult result =
                taskEventHistoryService.markCompleted(chatId, itemType, itemId);

        switch (result.status()) {
            case RECORDED -> sendText(chatId, "✅ Concluído: " + result.descriptionSnapshot());
            case ALREADY_RECORDED -> sendText(chatId, "ℹ️ Esse item já foi marcado como concluído hoje (" + result.descriptionSnapshot() + ").");
            case NOT_FOUND -> sendText(chatId, "⚠️ Item não encontrado ou você não tem permissão para alterá-lo.");
        }
    }

    private void handleSkip(long chatId, String[] parts) {
        if (parts.length < 3) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /skip rotina 1 [motivo] ou /skip agenda 1 [motivo]");
            return;
        }

        ScheduledItemType itemType = parseItemType(parts[1]);
        if (itemType == null) {
            sendText(chatId, "⚠️ Tipo inválido! Use 'rotina' ou 'agenda' (ex: /skip rotina 1 sem tempo).");
            return;
        }

        long itemId;
        try {
            itemId = Long.parseLong(parts[2].trim());
        } catch (NumberFormatException e) {
            sendText(chatId, "⚠️ ID inválido! Informe um número válido (ex: /skip rotina 1).");
            return;
        }

        String reason = parts.length >= 4 ? parts[3].trim() : null;
        TaskEventHistoryService.ItemActionResult result =
                taskEventHistoryService.markSkipped(chatId, itemType, itemId, reason);

        switch (result.status()) {
            case RECORDED -> {
                String suffix = (reason != null && !reason.isBlank()) ? " (Motivo: " + reason + ")" : "";
                sendText(chatId, "⏭️ Pulado: " + result.descriptionSnapshot() + suffix);
            }
            case ALREADY_RECORDED -> sendText(chatId, "ℹ️ Esse item já foi marcado como pulado hoje (" + result.descriptionSnapshot() + ").");
            case NOT_FOUND -> sendText(chatId, "⚠️ Item não encontrado ou você não tem permissão para alterá-lo.");
        }
    }

    private void handleHistory(long chatId, String[] parts) {
        int days = TaskEventHistoryService.DEFAULT_HISTORY_DAYS;
        if (parts.length >= 2) {
            try {
                days = Integer.parseInt(parts[1].trim());
                if (days < 1) {
                    sendText(chatId, "⚠️ Informe um número de dias maior que zero (ex: /historico 7).");
                    return;
                }
            } catch (NumberFormatException e) {
                sendText(chatId, "⚠️ Quantidade de dias inválida! Exemplo: /historico 7");
                return;
            }
        }

        List<TaskEventHistory> events = taskEventHistoryService.getRecentHistory(chatId, days);
        if (events.isEmpty()) {
            sendText(chatId, "📭 Nenhum evento registrado nos últimos " + days + " dia(s).");
            return;
        }

        StringBuilder sb = new StringBuilder("📜 <b>Histórico dos últimos ").append(days).append(" dia(s):</b>\n\n");
        int shown = 0;
        for (TaskEventHistory event : events) {
            if (shown >= MAX_HISTORY_ITEMS_DISPLAY) {
                sb.append("\n<i>... e mais ").append(events.size() - shown).append(" evento(s).</i>");
                break;
            }
            sb.append("• <code>").append(formatOccurredAt(event.getOccurredAt())).append("</code> ")
                    .append("<b>").append(event.getAction()).append("</b> ")
                    .append("[").append(event.getItemType()).append(" #").append(event.getItemId()).append("] ")
                    .append(escapeHtml(event.getDescriptionSnapshot()));
            if (event.getNotes() != null && !event.getNotes().isBlank()) {
                sb.append(" — <i>").append(escapeHtml(event.getNotes())).append("</i>");
            }
            sb.append("\n");
            shown++;
        }

        sendHTML(chatId, sb.toString());
    }

    private void handleListUsers(long chatId) {
        if (!userAccessService.isMaster(chatId)) {
            sendText(chatId, "🚫 Comando restrito ao administrador (MASTER).");
            return;
        }

        List<UserModel> users = userAccessService.listAllUsers(chatId);
        if (users.isEmpty()) {
            sendText(chatId, "Nenhum usuário cadastrado.");
            return;
        }

        StringBuilder sb = new StringBuilder("👥 <b>Usuários cadastrados:</b>\n\n");
        for (UserModel user : users) {
            sb.append("• <code>").append(user.getChatId()).append("</code> — ")
                    .append(escapeHtml(user.getDisplayName() != null ? user.getDisplayName() : "Sem nome"))
                    .append(" | <b>").append(user.getRole()).append("</b>")
                    .append(" | <i>").append(user.getStatus()).append("</i>\n");
        }
        sendHTML(chatId, sb.toString());
    }

    private void handleApproveUser(long chatId, String[] parts) {
        if (!userAccessService.isMaster(chatId)) {
            sendText(chatId, "🚫 Comando restrito ao administrador (MASTER).");
            return;
        }
        if (parts.length < 2) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /aprovar 123456789");
            return;
        }

        long targetChatId;
        try {
            targetChatId = Long.parseLong(parts[1].trim());
        } catch (NumberFormatException e) {
            sendText(chatId, "⚠️ Chat ID inválido! Informe um número válido (ex: /aprovar 123456789).");
            return;
        }

        UserAccessService.AdminActionResult result = userAccessService.approveUser(chatId, targetChatId);
        sendText(chatId, result.message());

        if (result.isSuccess()) {
            sendText(targetChatId, "✅ Seu acesso ao TeleTaskBot foi aprovado! Digite /ajuda para ver os comandos disponíveis.");
        }
    }

    private void handleBlockUser(long chatId, String[] parts) {
        if (!userAccessService.isMaster(chatId)) {
            sendText(chatId, "🚫 Comando restrito ao administrador (MASTER).");
            return;
        }
        if (parts.length < 2) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /bloquear 123456789");
            return;
        }

        long targetChatId;
        try {
            targetChatId = Long.parseLong(parts[1].trim());
        } catch (NumberFormatException e) {
            sendText(chatId, "⚠️ Chat ID inválido! Informe um número válido (ex: /bloquear 123456789).");
            return;
        }

        UserAccessService.AdminActionResult result = userAccessService.blockUser(chatId, targetChatId);
        sendText(chatId, result.message());

        if (result.isSuccess()) {
            sendText(targetChatId, "🚫 Seu acesso ao TeleTaskBot foi bloqueado pelo administrador.");
        }
    }

    private void handleAddRotina(long chatId, String[] parts) {
        if (parts.length < 4) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /addrotina segunda 15:00 Dentista");
            return;
        }

        String day = parts[1];
        String translatedDay = translateDayOfWeek(day);
        if (translatedDay == null) {
            sendText(chatId, "⚠️ Dia da semana inválido! Use segunda, terca, quarta, quinta, sexta, sabado ou domingo.");
            return;
        }

        String time = parts[2];
        if (!time.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            sendText(chatId, "⚠️ Formato de hora inválido! Use HH:mm (ex: 15:00).");
            return;
        }

        String description = parts[3];
        log.debug("Adicionando rotina para chatId={}: dia={}, hora={}, descricao={}", chatId, translatedDay, time, description);
        routineService.addWeeklyTask(chatId, time, description, translatedDay);
        sendText(chatId, "✅ Tarefa adicionada à rotina de " + translateDayToPt(translatedDay) + " às " + time + "!");
    }

    private void handleAddAgenda(long chatId, String[] parts) {
        if (parts.length < 4) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /addagenda 2026-07-12 15:00 Dentista");
            return;
        }
        String date = parts[1];
        if (!date.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            sendText(chatId, "⚠️ Formato de data inválido! Use AAAA-MM-DD (ex: 2026-07-12).");
            return;
        }
        String time = parts[2];
        if (!time.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            sendText(chatId, "⚠️ Formato de hora inválido! Use HH:mm (ex: 15:00).");
            return;
        }
        String description = parts[3];
        routineService.addEvent(chatId, date, time, description);
        sendText(chatId, "✅ Tarefa agendada para o dia " + date + "!");
    }

    private void handleDelRotina(long chatId, String[] parts) {
        if (parts.length < 2) {
            sendText(chatId, "⚠️ Formato inválido. Exemplo: /delrotina 1");
            return;
        }

        long id;
        try {
            id = Long.parseLong(parts[1].trim());
        } catch (NumberFormatException e) {
            sendText(chatId, "⚠️ ID inválido! Informe um número válido (ex: /delrotina 1).");
            return;
        }

        boolean removed = routineService.removeWeeklyTask(chatId, id);
        if (!removed) {
            sendText(chatId, "⚠️ Tarefa não encontrada ou você não tem permissão para removê-la.");
            return;
        }

        sendText(chatId, "✅ Tarefa " + id + " removida com sucesso!");
        sendWeeklyRoutine(chatId);
    }

    private void handleDelAgenda(long chatId, String[] parts) {
        if (parts.length < 2) {
            sendText(chatId, "⚠️ Formato inválido. Exemplo: /delagenda 1");
            return;
        }

        long id;
        try {
            id = Long.parseLong(parts[1].trim());
        } catch (NumberFormatException e) {
            sendText(chatId, "⚠️ ID inválido! Informe um número válido (ex: /delagenda 1).");
            return;
        }

        boolean removed = routineService.removeEvent(chatId, id);
        if (!removed) {
            sendText(chatId, "⚠️ Evento não encontrado ou você não tem permissão para removê-lo.");
            return;
        }

        sendText(chatId, "✅ Evento " + id + " removido com sucesso!");
        sendSpecificTasks(chatId);
    }

    private void sendWeeklyRoutine(long chatId) {
        List<TaskModel> allTasks = routineService.getTasksById(chatId);

        if (allTasks.isEmpty()) {
            sendText(chatId, "Sua rotina semanal está vazia.");
            return;
        }

        StringBuilder sb = new StringBuilder("📅 <b>Sua Rotina Semanal:</b>\n\n");
        String[] days = {"MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"};

        for (String day : days) {
            List<TaskModel> dayTasks = new ArrayList<>();
            for (TaskModel task : allTasks) {
                if (task.getDayOfWeek() != null && task.getDayOfWeek().equalsIgnoreCase(day)) {
                    dayTasks.add(task);
                }
            }
            if (!dayTasks.isEmpty()) {
                sb.append("<b>").append(translateDayToPt(day)).append(":</b>\n");
                for (TaskModel task : dayTasks) {
                    sb.append("  <code>").append(task.getId()).append("</code>. [")
                            .append(escapeHtml(task.getTime())).append("] - ")
                            .append(escapeHtml(task.getDescription())).append("\n");
                }
                sb.append("\n");
            }
        }
        sendHTML(chatId, sb.toString());
    }

    private void sendSpecificTasks(long chatId) {
        List<EventModel> allEvents = routineService.getEventsById(chatId);

        if (allEvents.isEmpty()) {
            sendText(chatId, "Sua agenda está vazia.");
            return;
        }

        StringBuilder sb = new StringBuilder("📅 <b>Sua Agenda:</b>\n\n");

        for (EventModel event : allEvents) {
            sb.append("<code>").append(event.getId()).append(".</code>")
                    .append("<b> ").append(escapeHtml(event.getDate()))
                    .append(" - ").append(escapeHtml(event.getTime()))
                    .append(" - ").append(escapeHtml(event.getDescription())).append(".</b>\n");
        }

        sendHTML(chatId, sb.toString());
    }

    private String getDailyReportMessage(LocalDate date, long chatId) {
        List<ScheduledItem> routine = routineService.getRoutineByDay(date, chatId);
        String ptDay = translateDayToPt(date.getDayOfWeek().name());
        String formattedDate = date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        StringBuilder sb = new StringBuilder();
        sb.append("🌅 <b>BOM DIA! Sua agenda de hoje (").append(ptDay).append(" - ").append(formattedDate).append("):</b>\n\n");

        if (routine.isEmpty()) {
            sb.append("Você não tem nenhuma tarefa agendada para hoje! Aproveite seu dia. 😊");
        } else {
            for (ScheduledItem r : routine) {
                sb.append("⏰ <b>").append(escapeHtml(r.getTime())).append("</b> - ")
                        .append(escapeHtml(r.getDescription())).append("\n");
            }
        }
        return sb.toString();
    }

    private void sendHelp(long chatId, boolean isMaster) {
        StringBuilder helpText = new StringBuilder("""
                🤖 <b>Comandos do TeleTaskBot:</b>
                
                🌅 <b>Visualização:</b>
                /hoje - Mostra as tarefas programadas para hoje
                /rotina - Mostra a rotina semanal recorrente
                /agenda - Mostra as tarefas com data específica
                /historico [dias] - Mostra o histórico de eventos (padrão: 7 dias)
                
                ➕ <b>Adicionar:</b>
                /addrotina &lt;dia&gt; &lt;HH:MM&gt; &lt;tarefa&gt; - Adiciona tarefa semanal recorrente (ex: <code>/addrotina segunda 08:30 Academia</code>)
                /addagenda &lt;AAAA-MM-DD&gt; &lt;HH:MM&gt; &lt;tarefa&gt; - Agenda em data específica (ex: <code>/addagenda 2026-07-12 15:00 Dentista</code>)
                
                ✅ <b>Acompanhamento:</b>
                /done &lt;rotina|agenda&gt; &lt;id&gt; - Marca item como concluído hoje (ex: <code>/done rotina 1</code>)
                /skip &lt;rotina|agenda&gt; &lt;id&gt; [motivo] - Marca item como pulado hoje (ex: <code>/skip rotina 1 chuva</code>)
                
                ❌ <b>Remover:</b>
                /delrotina &lt;id&gt; - Remove tarefa da rotina semanal (ex: <code>/delrotina 1</code>)
                /delagenda &lt;id&gt; - Remove tarefa agendada específica (ex: <code>/delagenda 1</code>)""");

        if (isMaster) {
            helpText.append("""
                    
                    
                    🛡️ <b>Administração (MASTER):</b>
                    /usuarios - Lista usuários cadastrados com papel e status
                    /aprovar &lt;chatId&gt; - Aprova o acesso de um usuário
                    /bloquear &lt;chatId&gt; - Bloqueia o acesso de um usuário""");
        }

        helpText.append("\n\n💡 <i>Usuários aprovados recebem sua rotina automaticamente todos os dias às 07:00 AM (com catch-up ao ligar o PC depois das 07h)!</i>");
        sendHTML(chatId, helpText.toString());
    }

    private boolean sendText(long chatId, String text) {
        SendMessage message = SendMessage.builder()
                .chatId(chatId)
                .text(text)
                .build();
        try {
            telegramClient.execute(message);
            return true;
        } catch (TelegramApiException e) {
            log.error("Erro ao enviar mensagem de texto para chatId={}", chatId, e);
            return false;
        }
    }

    private boolean sendHTML(long chatId, String text) {
        SendMessage message = SendMessage.builder()
                .chatId(chatId)
                .text(text)
                .parseMode("HTML")
                .build();
        try {
            telegramClient.execute(message);
            return true;
        } catch (TelegramApiException e) {
            log.error("Erro ao enviar mensagem HTML para chatId={}", chatId, e);
            return false;
        }
    }

    private ScheduledItemType parseItemType(String rawType) {
        if (rawType == null) {
            return null;
        }
        return switch (rawType.trim().toLowerCase()) {
            case "rotina", "routine" -> ScheduledItemType.ROUTINE;
            case "agenda", "evento", "event" -> ScheduledItemType.AGENDA;
            default -> null;
        };
    }

    private String formatOccurredAt(String occurredAtIso) {
        if (occurredAtIso == null) {
            return "";
        }
        try {
            return Instant.parse(occurredAtIso)
                    .atZone(DailyReportService.SAO_PAULO_ZONE)
                    .format(HISTORY_TIME_FORMAT);
        } catch (DateTimeParseException e) {
            return occurredAtIso;
        }
    }

    private String normalizeCommand(String rawCommand) {
        String cmd = rawCommand.toLowerCase();
        int atIndex = cmd.indexOf('@');
        return atIndex > 0 ? cmd.substring(0, atIndex) : cmd;
    }

    private String extractDisplayName(User from) {
        if (from == null) {
            return null;
        }
        StringBuilder name = new StringBuilder();
        if (from.getFirstName() != null && !from.getFirstName().isBlank()) {
            name.append(from.getFirstName().trim());
        }
        if (from.getLastName() != null && !from.getLastName().isBlank()) {
            if (!name.isEmpty()) {
                name.append(" ");
            }
            name.append(from.getLastName().trim());
        }
        if (from.getUserName() != null && !from.getUserName().isBlank()) {
            if (!name.isEmpty()) {
                name.append(" (@").append(from.getUserName().trim()).append(")");
            } else {
                name.append("@").append(from.getUserName().trim());
            }
        }
        return name.isEmpty() ? null : name.toString();
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private String translateDayOfWeek(String ptDay) {
        String normalized = ptDay.toLowerCase()
                .replace("-feira", "")
                .replace("á", "a")
                .replace("ç", "c")
                .trim();
        return switch (normalized) {
            case "segunda" -> "MONDAY";
            case "terca" -> "TUESDAY";
            case "quarta" -> "WEDNESDAY";
            case "quinta" -> "THURSDAY";
            case "sexta" -> "FRIDAY";
            case "sabado" -> "SATURDAY";
            case "domingo" -> "SUNDAY";
            default -> null;
        };
    }

    private String translateDayToPt(String englishDay) {
        return switch (englishDay) {
            case "MONDAY" -> "Segunda-feira";
            case "TUESDAY" -> "Terça-feira";
            case "WEDNESDAY" -> "Quarta-feira";
            case "THURSDAY" -> "Quinta-feira";
            case "FRIDAY" -> "Sexta-feira";
            case "SATURDAY" -> "Sábado";
            case "SUNDAY" -> "Domingo";
            default -> englishDay;
        };
    }
}
