package pedro.TeleTaskBot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import pedro.TeleTaskBot.config.RoutineConfig;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.TaskModel;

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
        config.getWeeklyRoutine().get(day).add(new TaskModel(time, description));
        saveToFile();
    }

    public synchronized boolean removeWeeklyTask(String dayOfWeek, int index) {
        String day = dayOfWeek.toUpperCase();
        List<TaskModel> taskModels = config.getWeeklyRoutine().get(day);
        if (taskModels != null && index >= 0 && index < taskModels.size()) {
            taskModels.remove(index);
            saveToFile();
            return true;
        }
        return false;
    }

    public synchronized void addSpecificTask(String date, String time, String description) {
        config.getSpecificTasks().add(new EventModel(date, time, description));
        saveToFile();
    }

    public synchronized boolean removeSpecificTask(int index) {
        List<EventModel> tasks = config.getSpecificTasks();
        if (index >= 0 && index < tasks.size()) {
            tasks.remove(index);
            saveToFile();
            return true;
        }
        return false;
    }

    public List<TaskModel> getTasksForDate(LocalDate date) {
        List<TaskModel> dailyTaskModels = new ArrayList<>();

        // 1. Pega rotina semanal para o dia da semana correspondente (ex: MONDAY)
        String dayOfWeekName = date.getDayOfWeek().name();
        List<TaskModel> weekly = config.getWeeklyRoutine().get(dayOfWeekName);
        if (weekly != null) {
            dailyTaskModels.addAll(weekly);
        }

        // 2. Pega tarefas específicas para esta data (yyyy-MM-dd)
        String dateStr = date.toString();
        for (EventModel st : config.getSpecificTasks()) {
            if (st.getDate().equals(dateStr)) {
                dailyTaskModels.add(new TaskModel(st.getTime(), st.getDescription()));
            }
        }

        // 3. Ordena as tarefas pelo horário chronologicamente
        dailyTaskModels.sort(Comparator.comparing(TaskModel::getTime));

        return dailyTaskModels;
    }

    public RoutineConfig getConfig() {
        return config;
    }
}
