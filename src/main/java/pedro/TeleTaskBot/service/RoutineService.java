package pedro.TeleTaskBot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import jakarta.transaction.Transactional;
import jdk.jfr.Event;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import pedro.TeleTaskBot.config.RoutineConfig;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.ScheduledItem;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.repository.EventRepository;
import pedro.TeleTaskBot.repository.TaskRepository;
import pedro.TeleTaskBot.repository.UserRepository;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class RoutineService {
    private RoutineConfig config;

    private final UserRepository userRepository;
    private final TaskRepository taskRepository;
    private final EventRepository eventRepository;

    public RoutineService(UserRepository userRepository, TaskRepository taskRepository, EventRepository eventRepository) {
        this.userRepository = userRepository;
        this.taskRepository =  taskRepository;
        this.eventRepository = eventRepository;
    }

    public Long getChatId() {
        return userRepository.findAll().stream()
                .findFirst()
                .map(UserModel::getChatId)
                .orElse(null);
    }


    public synchronized void setChatId(Long chatId) {
        if (config.getChatId() == null || !config.getChatId().equals(chatId)) {
            config.setChatId(chatId);
        }
    }

    @Transactional
    public synchronized void addWeeklyTask(long chatId, String time, String description) {

        UserModel user = userRepository.findByChatId(chatId)
                .orElseGet(()->{ // Se não achar, cria um novo usuario na tabela.
           UserModel newUser = new UserModel();
           newUser.setChatId(chatId);
           return userRepository.save(newUser);
        });

        TaskModel task = new TaskModel(time,description);
        task.setUser(user);

        taskRepository.save(task);

    }

    @Transactional
    public synchronized boolean removeWeeklyTask(long index) {
        TaskModel task = taskRepository.findById(index).orElseGet(()->{
            return null;
        });

        if (task == null) return false;

        taskRepository.delete(task);
        return true;
    }

    @Transactional
    public synchronized void addEvent(long chatId, String date, String time, String description) {
        UserModel user = userRepository.findByChatId(chatId).orElseGet(()->{
           UserModel newUser = new UserModel();
           newUser.setChatId(chatId);
           return userRepository.save(newUser);
        });

        EventModel event = new EventModel(date, time, description);
        event.setUser(user);
        eventRepository.save(event);
    }

    @Transactional
    public synchronized boolean removeEvent(long index) {
        EventModel event = eventRepository.findById(index).orElseGet(()->{
            return null;
        });

        if (event == null) return false;

        eventRepository.delete(event);
        return true;
    }

    @Transactional
    public List<TaskModel> getTasksForDate(LocalDate date, long chatId) {
        UserModel user = userRepository.findByChatId(chatId).orElseGet(()->{
            UserModel newUser = new UserModel();
            newUser.setChatId(chatId);
            return userRepository.save(newUser);
        });

        String day = date.getDayOfWeek().toString();
        List<TaskModel> tasks = taskRepository.findByDayOfWeek(chatId, day);

        return tasks;
    }

    @Transactional
    public List<EventModel> getEventsForDate(LocalDate date, long chatId) {
        UserModel user = userRepository.findByChatId(chatId).orElseGet(() -> {
            UserModel newUser = new UserModel();
            newUser.setChatId(chatId);
            return userRepository.save(newUser);
        });

        List<EventModel> events = eventRepository.findByDate(chatId, date.toString());
        return user.getEventModelList();
    }

    public List<ScheduledItem> getRoutineByDay(LocalDate date, long chatId) {
         List<ScheduledItem> routine = new ArrayList<>();

         for(EventModel event : getEventsForDate(date, chatId)) {
             if(event.getDate() != null && event.getDate().equals(date.toString())) {
             routine.add(event);
             }
         }

         for(TaskModel task : getTasksForDate(date, chatId)) {
            if(task.getDayOfWeek() != null && task.getDayOfWeek().equals(date.getDayOfWeek())){
                routine.add(task);
            }
         }

         routine.sort(Comparator.comparing(ScheduledItem::getTime));

         return routine;
    }

//    public RoutineConfig getConfig() {
//        return config;
//    }
}
