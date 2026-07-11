package pedro.TeleTaskBot.bot;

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
import pedro.TeleTaskBot.config.RoutineConfig;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.service.RoutineService;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class TaskBot implements SpringLongPollingBot, LongPollingSingleThreadUpdateConsumer {

    private final TelegramClient telegramClient;
    private final RoutineService routineService;

    private final String botToken = "8839190919:AAH-iTMoLXGGyxKQUuJyCx4Xwa6sZVTifr8";

    public TaskBot(RoutineService routineService) {
        this.routineService = routineService;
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
        this.checkAndSendMorningReport();
        if (update.hasMessage() && update.getMessage().hasText()) {
            String messageText = update.getMessage().getText().trim();
            long chatId = update.getMessage().getChatId();

            // Salva ou atualiza o chat ID do usuário
            routineService.setChatId(chatId);

            // Analisa e executa comandos
            String[] parts = messageText.split(" ", 4);
            String command = parts[0].toLowerCase();

            switch (command) {
                case "/start", "/help", "/ajuda" -> sendHelp(chatId);
                case "/hoje", "/today" -> sendHTML(chatId, getDailyReportMessage(LocalDate.now()));
                case "/rotina", "/routine" -> sendWeeklyRoutine(chatId);
                case "/agenda", "/schedule" -> sendSpecificTasks(chatId);
                case "/addrotina" -> handleAddRotina(chatId, parts);
                case "/addagenda" -> handleAddAgenda(chatId, parts);
                case "/delrotina" -> handleDelRotina(chatId, messageText);
                case "/delagenda" -> handleDelAgenda(chatId, messageText);
                default -> sendText(chatId, "Comando não reconhecido. Digite /ajuda para ver os comandos disponíveis.");
            }
        }
    }

    // Verifica e envia o relatório se o horário estiver entre 7 e 8 da manhã (fuso de Brasília)
    public void checkAndSendMorningReport() {
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(java.time.ZoneId.of("America/Sao_Paulo"));
        int hour = now.getHour();
        
        System.out.println("Ping recebido do UptimeRobot às " + now + " (Hora: " + hour + ")");

        // Verifica se a hora está entre 7 e 8 da manhã (07:00 até 07:59:59)
        //if (hour == 7) {
            LocalDate today = now.toLocalDate();
            String todayStr = today.toString(); // yyyy-MM-dd

            // Só envia se ainda não tiver enviado hoje
            String lastSent = routineService.getConfig().getLastReportSentDate();
            if (lastSent == null || !lastSent.equals(todayStr)) {
                Long chatId = routineService.getChatId();
                if (chatId != null) {
                    String report = getDailyReportMessage(today);
                    sendHTML(chatId, report);

                    // Salva a data de envio de forma persistente para não duplicar no mesmo dia
                    // routineService.getConfig().setLastReportSentDate(todayStr);
                    routineService.saveToFile();
                    System.out.println("Relatório diário enviado com sucesso para o chatId: " + chatId);
                }
            } else {
                System.out.println("Relatório de hoje já foi enviado anteriormente.");
            }
        //}
    }

    @EventListener(ApplicationReadyEvent.class)
    public void sendStartupReport() {
        System.out.println("Servidor iniciado. Enviando relatório de hoje automaticamente...");
        Long chatId = routineService.getChatId();
        if (chatId != null) {
            String report = getDailyReportMessage(LocalDate.now());
            sendHTML(chatId, report);
            System.out.println("Relatório de inicialização enviado com sucesso para o chatId: " + chatId);
        } else {
            System.err.println("Não foi possível enviar o relatório de inicialização: chatId ainda não cadastrado.");
        }
    }

    private void handleAddRotina(long chatId, String[] parts) {
        if (parts.length < 4) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /addrotina segunda 08:30 Academia");
            return;
        }
        String ptDay = parts[1];
        String englishDay = translateDayOfWeek(ptDay);
        if (englishDay == null) {
            sendText(chatId, "⚠️ Dia da semana inválido! Escolha entre: segunda, terca, quarta, quinta, sexta, sabado ou domingo.");
            return;
        }
        String time = parts[2];
        if (!time.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            sendText(chatId, "⚠️ Formato de hora inválido! Use HH:mm (ex: 08:30).");
            return;
        }
        String description = parts[3];
        routineService.addWeeklyTask(englishDay, time, description);
        sendText(chatId, "✅ Tarefa adicionada à rotina de " + translateDayToPt(englishDay) + "!");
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
        routineService.addSpecificTask(date, time, description);
        sendText(chatId, "✅ Tarefa agendada para o dia " + date + "!");
    }

    private void handleDelRotina(long chatId, String messageText) {
        String[] parts = messageText.split(" ");
        if (parts.length < 3) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /delrotina segunda 0");
            return;
        }
        String englishDay = translateDayOfWeek(parts[1]);
        if (englishDay == null) {
            sendText(chatId, "⚠️ Dia da semana inválido.");
            return;
        }
        try {
            int index = Integer.parseInt(parts[2]);
            boolean removed = routineService.removeWeeklyTask(englishDay, index);
            if (removed) {
                sendText(chatId, "✅ Tarefa removida da rotina de " + translateDayToPt(englishDay) + "!");
            } else {
                sendText(chatId, "❌ Índice inválido para o dia especificado.");
            }
        } catch (NumberFormatException e) {
            sendText(chatId, "⚠️ O índice deve ser um número inteiro.");
        }
    }

    private void handleDelAgenda(long chatId, String messageText) {
        String[] parts = messageText.split(" ");
        if (parts.length < 2) {
            sendText(chatId, "⚠️ Uso incorreto. Exemplo: /delagenda 0");
            return;
        }
        try {
            int index = Integer.parseInt(parts[1]);
            boolean removed = routineService.removeSpecificTask(index);
            if (removed) {
                sendText(chatId, "✅ Tarefa agendada removida com sucesso!");
            } else {
                sendText(chatId, "❌ Índice inválido.");
            }
        } catch (NumberFormatException e) {
            sendText(chatId, "⚠️ O índice deve ser um número inteiro.");
        }
    }

    private void sendWeeklyRoutine(long chatId) {
        RoutineConfig config = routineService.getConfig();
        if (config.getWeeklyRoutine().isEmpty() || config.getWeeklyRoutine().values().stream().allMatch(List::isEmpty)) {
            sendText(chatId, "Sua rotina semanal está vazia.");
            return;
        }
        StringBuilder sb = new StringBuilder("📅 <b>Sua Rotina Semanal:</b>\n\n");
        String[] days = {"MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"};
        for (String day : days) {
            List<TaskModel> taskModels = config.getWeeklyRoutine().get(day);
            if (taskModels != null && !taskModels.isEmpty()) {
                sb.append("<b>").append(translateDayToPt(day)).append(":</b>\n");
                for (int i = 0; i < taskModels.size(); i++) {
                    sb.append("  <code>").append(i).append("</code>. ").append(taskModels.get(i).toString()).append("\n");
                }
                sb.append("\n");
            }
        }
        sendHTML(chatId, sb.toString());
    }

    private void sendSpecificTasks(long chatId) {
        List<EventModel> tasks = routineService.getConfig().getSpecificTasks();
        if (tasks.isEmpty()) {
            sendText(chatId, "Sua agenda de tarefas específicas está vazia.");
            return;
        }
        StringBuilder sb = new StringBuilder("📅 <b>Suas Tarefas Agendadas:</b>\n\n");
        for (int i = 0; i < tasks.size(); i++) {
            EventModel st = tasks.get(i);
            sb.append("<code>").append(i).append("</code>. [").append(st.getDate()).append(" ").append(st.getTime()).append("] - ").append(st.getDescription()).append("\n");
        }
        sendHTML(chatId, sb.toString());
    }

    private String getDailyReportMessage(LocalDate date) {
        List<TaskModel> taskModels = routineService.getTasksForDate(date);
        String ptDay = translateDayToPt(date.getDayOfWeek().name());
        String formattedDate = date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        StringBuilder sb = new StringBuilder();
        sb.append("🌅 <b>BOM DIA! Sua agenda de hoje (").append(ptDay).append(" - ").append(formattedDate).append("):</b>\n\n");

        if (taskModels.isEmpty()) {
            sb.append("Você não tem nenhuma tarefa agendada para hoje! Aproveite seu dia. 😊");
        } else {
            for (TaskModel t : taskModels) {
                sb.append("⏰ <b>").append(t.getTime()).append("</b> - ").append(t.getDescription()).append("\n");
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
                /delrotina &lt;dia&gt; &lt;índice&gt; - Remove tarefa da rotina semanal (ex: `/delrotina segunda 0`)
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
        switch (normalized) {
            case "segunda": return "MONDAY";
            case "terca": return "TUESDAY";
            case "quarta": return "WEDNESDAY";
            case "quinta": return "THURSDAY";
            case "sexta": return "FRIDAY";
            case "sabado": return "SATURDAY";
            case "domingo": return "SUNDAY";
            default: return null;
        }
    }

    private String translateDayToPt(String englishDay) {
        switch (englishDay) {
            case "MONDAY": return "Segunda-feira";
            case "TUESDAY": return "Terça-feira";
            case "WEDNESDAY": return "Quarta-feira";
            case "THURSDAY": return "Quinta-feira";
            case "FRIDAY": return "Sexta-feira";
            case "SATURDAY": return "Sábado";
            case "SUNDAY": return "Domingo";
            default: return englishDay;
        }
    }
}
