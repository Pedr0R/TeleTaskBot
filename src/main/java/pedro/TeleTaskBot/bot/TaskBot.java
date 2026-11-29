package pedro.TeleTaskBot.bot;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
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
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.service.RoutineService;
import pedro.TeleTaskBot.service.UserAccessService;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Component
public class TaskBot implements SpringLongPollingBot, LongPollingSingleThreadUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(TaskBot.class);

    private final TelegramClient telegramClient;
    private final RoutineService routineService;
    private final UserAccessService userAccessService;
    private final String botToken;

    @Autowired
    public TaskBot(RoutineService routineService,
                   UserAccessService userAccessService,
                   @Value("${telegram.bot.token}") String botToken) {
        this(routineService, userAccessService, botToken, new OkHttpTelegramClient(botToken));
    }

    TaskBot(RoutineService routineService,
            UserAccessService userAccessService,
            String botToken,
            TelegramClient telegramClient) {
        this.routineService = routineService;
        this.userAccessService = userAccessService;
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
            case "/hoje", "/today" -> sendHTML(chatId, getDailyReportMessage(LocalDate.now(), chatId));
            case "/rotina", "/routine" -> sendWeeklyRoutine(chatId);
            case "/agenda", "/schedule" -> sendSpecificTasks(chatId);
            case "/addrotina" -> handleAddRotina(chatId, parts);
            case "/addagenda" -> handleAddAgenda(chatId, parts);
            case "/delrotina" -> handleDelRotina(chatId, parts);
            case "/delagenda" -> handleDelAgenda(chatId, parts);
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

    public void sendMorningReport() {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of("America/Sao_Paulo"));
        int hour = now.getHour();
        int min = now.getMinute();

        log.info("Ping recebido do UptimeRobot às {} (Hora: {})", now, hour);

        if (hour == 7 && min < 15) {
            LocalDate today = now.toLocalDate();
            List<UserModel> approvedUsers = userAccessService.getApprovedUsers();
            for (UserModel user : approvedUsers) {
                String report = getDailyReportMessage(today, user.getChatId());
                sendHTML(user.getChatId(), report);
                log.info("Relatório diário enviado com sucesso para o chatId: {}", user.getChatId());
            }
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void sendStartupReport() {
        log.info("Servidor iniciado. Enviando relatório de hoje automaticamente...");
        List<UserModel> approvedUsers = userAccessService.getApprovedUsers();
        if (approvedUsers.isEmpty()) {
            log.warn("Não foi possível enviar o relatório de inicialização: nenhum usuário aprovado encontrado.");
            return;
        }

        LocalDate today = LocalDate.now();
        for (UserModel user : approvedUsers) {
            String report = getDailyReportMessage(today, user.getChatId());
            sendHTML(user.getChatId(), report);
            log.info("Relatório de inicialização enviado com sucesso para o chatId: {}", user.getChatId());
        }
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
                
                ➕ <b>Adicionar:</b>
                /addrotina &lt;dia&gt; &lt;HH:MM&gt; &lt;tarefa&gt; - Adiciona tarefa semanal recorrente (ex: <code>/addrotina segunda 08:30 Academia</code>)
                /addagenda &lt;AAAA-MM-DD&gt; &lt;HH:MM&gt; &lt;tarefa&gt; - Agenda em data específica (ex: <code>/addagenda 2026-07-12 15:00 Dentista</code>)
                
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

        helpText.append("\n\n💡 <i>Usuários aprovados recebem sua rotina automaticamente todos os dias às 07:00 AM!</i>");
        sendHTML(chatId, helpText.toString());
    }

    private void sendText(long chatId, String text) {
        SendMessage message = SendMessage.builder()
                .chatId(chatId)
                .text(text)
                .build();
        try {
            telegramClient.execute(message);
        } catch (TelegramApiException e) {
            log.error("Erro ao enviar mensagem de texto para chatId={}", chatId, e);
        }
    }

    private void sendHTML(long chatId, String text) {
        SendMessage message = SendMessage.builder()
                .chatId(chatId)
                .text(text)
                .parseMode("HTML")
                .build();
        try {
            telegramClient.execute(message);
        } catch (TelegramApiException e) {
            log.error("Erro ao enviar mensagem HTML para chatId={}", chatId, e);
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
