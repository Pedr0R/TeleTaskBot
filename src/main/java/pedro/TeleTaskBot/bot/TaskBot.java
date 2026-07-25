package pedro.TeleTaskBot.bot;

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
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.ScheduledItem;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.service.RoutineService;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Component
public class TaskBot implements SpringLongPollingBot, LongPollingSingleThreadUpdateConsumer {

    private final TelegramClient telegramClient;
    private final RoutineService routineService;
    private final String botToken;

    public TaskBot(RoutineService routineService, @Value("${telegram.bot.token}") String botToken) {
        this.routineService = routineService;
        this.botToken = botToken;
        this.telegramClient = new OkHttpTelegramClient(botToken);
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
        if (update.hasMessage() && update.getMessage().hasText()) {
            String messageText = update.getMessage().getText().trim();
            long chatId = update.getMessage().getChatId();

            // Analisa e executa comandos
            String[] parts = messageText.split(" ", 4);
            String command = parts[0].toLowerCase();

            switch (command) {
                case "/start", "/help", "/ajuda" -> sendHelp(chatId);
                case "/hoje", "/today" -> sendHTML(chatId, getDailyReportMessage(LocalDate.now(), chatId));
                case "/rotina", "/routine" -> sendWeeklyRoutine(chatId);
                case "/agenda", "/schedule" -> sendSpecificTasks(chatId);
                case "/addrotina" -> handleAddRotina(chatId, parts);
                case "/addagenda" -> handleAddAgenda(chatId, parts);
                case "/delrotina" -> handleDelRotina(parts);
                case "/delagenda" -> handleDelAgenda(parts);
                default -> sendText(chatId, "Comando não reconhecido. Digite /ajuda para ver os comandos disponíveis.");
            }
        }
    }

    public void sendMorningReport() {
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(java.time.ZoneId.of("America/Sao_Paulo"));
        int hour = now.getHour();
        int min = now.getMinute();

        System.out.println("Ping recebido do UptimeRobot às " + now + " (Hora: " + hour + ")");

        if (hour == 7 && min < 15) {
            LocalDate today = now.toLocalDate();

            Long chatId = routineService.getChatId();
            if (chatId != null) {
                String report = getDailyReportMessage(today, chatId);
                sendHTML(chatId, report);

                //routineService.getConfig().setLastReportSentDate(todayStr);
                System.out.println("Relatório diário enviado com sucesso para o chatId: " + chatId);
            }
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void sendStartupReport() {
        System.out.println("Servidor iniciado. Enviando relatório de hoje automaticamente...");
        Long chatId = routineService.getChatId();
        if (chatId != null) {
            String report = getDailyReportMessage(LocalDate.now(), chatId);
            sendHTML(chatId, report);
            System.out.println("Relatório de inicialização enviado com sucesso para o chatId: " + chatId);
        } else {
            System.err.println("Não foi possível enviar o relatório de inicialização: chatId ainda não cadastrado.");
        }
    }

    private void handleAddRotina(long chatId, String[] parts) {
        if (parts.length < 4) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /addrotina segunda 15:00 Dentista");
            return;
        }
        String day = parts[1];
        String time = parts[2];
        if (!time.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            sendText(chatId, "⚠️ Formato de hora inválido! Use HH:mm (ex: 15:00).");
            return;
        }
        String description = parts[3];
        System.out.println(description);
        routineService.addWeeklyTask(chatId, time, description, translateDayOfWeek(day));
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

    private void handleDelRotina(String[] parts) {
        long chatId = routineService.getChatId();
        if (parts.length < 2) {
            sendText(chatId,"Formato inválido. (ex: `/delrotina 0`)");
            return;
        }

        long id = Long.parseLong(parts[1]);
        routineService.removeWeeklyTask(id);
        sendText(chatId, id + " removido com sucesso!");
        sendWeeklyRoutine(routineService.getChatId());
    }

    private void handleDelAgenda(String[] parts) {
        long chatId = routineService.getChatId();
        if (parts.length < 2) {
            sendText(chatId,"Formato inválido. (ex: `/delagenda 0`)");
            return;
        }

        long id = Long.parseLong(parts[1]);
        routineService.removeEvent(id);
        sendText(chatId, id + " removido com sucesso!");
        sendSpecificTasks(routineService.getChatId());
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
                            .append(task.getTime()).append("] - ").append(task.getDescription()).append("\n");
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
            sb.append("<code>").append(event.getId()).append(".</code>").append("<b> ").append(event.getDate()).append(" - ").append(event.getTime()).append(" - ").append(event.getDescription()).append(".</b>\n");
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
                sb.append("⏰ <b>").append(r.getTime()).append("</b> - ").append(r.getDescription()).append("\n");
            }
        }
        return sb.toString();
    }

    private void sendHelp(long chatId) {
        String helpText = """
                🤖 <b>Comandos do TeleTaskBot:</b>
                
                🌅 <b>Visualização:</b>
                /hoje - Mostra as tarefas programadas para hoje
                /rotina - Mostra a rotina semanal recorrente
                /agenda - Mostra as tarefas com data específica
                
                ➕ <b>Adicionar:</b>
                /addrotina &lt;dia&gt; &lt;HH:MM&gt; &lt;tarefa&gt; - Adiciona tarefa semanal recorrente (ex: `/addrotina segunda 08:30 Academia`)
                /addagenda &lt;AAAA-MM-DD&gt; &lt;HH:MM&gt; &lt;tarefa&gt; - Agenda em data específica (ex: `/addagenda 2026-07-12 15:00 Dentista`)
                
                ❌ <b>Remover:</b>
                /delrotina &lt;índice&gt; - Remove tarefa da rotina semanal (ex: `/delrotina 0`)
                /delagenda &lt;índice&gt; - Remove tarefa agendada específica (ex: `/delagenda 0`)
                
                💡 <i>O bot salvará seu Chat ID na primeira interação e enviará sua rotina automaticamente todos os dias às 07:00 AM!</i>""";
        sendHTML(chatId, helpText);
    }

    private void sendText(long chatId, String text) {
        SendMessage message = SendMessage.builder()
                .chatId(chatId)
                .text(text)
                .build();
        try {
            telegramClient.execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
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
            e.printStackTrace();
        }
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
