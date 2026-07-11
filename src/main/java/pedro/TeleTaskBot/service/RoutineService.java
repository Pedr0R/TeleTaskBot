package pedro.TeleTaskBot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import pedro.TeleTaskBot.bot.TaskBot;
import pedro.TeleTaskBot.config.RoutineConfig;
import pedro.TeleTaskBot.model.SpecificTask;
import pedro.TeleTaskBot.model.Task;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class RoutineService {

    private final String FILE_PATH = "routine.json";
    private final ObjectMapper objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private RoutineConfig config;

    @PostConstruct
    public void init() {
        File file = new File(FILE_PATH);
        if (file.exists()) {
            try {
                config = objectMapper.readValue(file, RoutineConfig.class);
            } catch (IOException e) {
                System.err.println("Erro ao carregar o arquivo de rotina. Criando um novo.");
                e.printStackTrace();
                config = new RoutineConfig();
            }
        } else {
            config = new RoutineConfig();
            saveToFile();
        }
    }

    public synchronized void saveToFile() {
        try {
            objectMapper.writeValue(new File(FILE_PATH), config);
        } catch (IOException e) {
            System.err.println("Erro ao salvar o arquivo de rotina.");
            e.printStackTrace();
        }
    }

    public Long getChatId() {
        return config.getChatId();
    }

    public synchronized void setChatId(Long chatId) {
        if (config.getChatId() == null || !config.getChatId().equals(chatId)) {
            config.setChatId(chatId);
            saveToFile();
        }
    }

    public synchronized void addWeeklyTask(String dayOfWeek, String time, String description) {
        String day = dayOfWeek.toUpperCase();
        config.getWeeklyRoutine().putIfAbsent(day, new ArrayList<>());
        config.getWeeklyRoutine().get(day).add(new Task(time, description));
        saveToFile();
    }

    public synchronized boolean removeWeeklyTask(String dayOfWeek, int index) {
        String day = dayOfWeek.toUpperCase();
        List<Task> tasks = config.getWeeklyRoutine().get(day);
        if (tasks != null && index >= 0 && index < tasks.size()) {
            tasks.remove(index);
            saveToFile();
            return true;
        }
        return false;
    }

    public synchronized void addSpecificTask(String date, String time, String description) {
        config.getSpecificTasks().add(new SpecificTask(date, time, description));
        saveToFile();
    }

    public synchronized boolean removeSpecificTask(int index) {
        List<SpecificTask> tasks = config.getSpecificTasks();
        if (index >= 0 && index < tasks.size()) {
            tasks.remove(index);
            saveToFile();
            return true;
        }
        return false;
    }

    public List<Task> getTasksForDate(LocalDate date) {
        List<Task> dailyTasks = new ArrayList<>();

        // 1. Pega rotina semanal para o dia da semana correspondente (ex: MONDAY)
        String dayOfWeekName = date.getDayOfWeek().name();
        List<Task> weekly = config.getWeeklyRoutine().get(dayOfWeekName);
        if (weekly != null) {
            dailyTasks.addAll(weekly);
        }

        // 2. Pega tarefas específicas para esta data (yyyy-MM-dd)
        String dateStr = date.toString();
        for (SpecificTask st : config.getSpecificTasks()) {
            if (st.getDate().equals(dateStr)) {
                dailyTasks.add(new Task(st.getTime(), st.getDescription()));
            }
        }

        // 3. Ordena as tarefas pelo horário chronologicamente
        dailyTasks.sort(Comparator.comparing(Task::getTime));

        return dailyTasks;
    }

    public RoutineConfig getConfig() {
        return config;
    }
}
