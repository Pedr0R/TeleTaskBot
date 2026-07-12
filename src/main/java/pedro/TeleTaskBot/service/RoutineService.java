package pedro.TeleTaskBot.service;

import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import pedro.TeleTaskBot.config.RoutineConfig;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.ScheduledItem;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.repository.EventRepository;
import pedro.TeleTaskBot.repository.TaskRepository;
import pedro.TeleTaskBot.repository.UserRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class RoutineService {
    // private RoutineConfig config;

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
//        if (config.getChatId() == null || !config.getChatId().equals(chatId)) {
//            config.setChatId(chatId);
//        }
    }

    @Transactional
    public synchronized void addWeeklyTask(long chatId, String time, String description, String day) {

        UserModel user = userRepository.findByChatId(chatId)
                .orElseGet(()->{ // Se não achar, cria um novo usuario na tabela.
           UserModel newUser = new UserModel();
           newUser.setChatId(chatId);
           return userRepository.save(newUser);
        });

        TaskModel task = new TaskModel(time,description,day);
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
        String day = date.getDayOfWeek().name();
        return taskRepository.findByUserChatIdAndDayOfWeek(chatId, day);
    }

    @Transactional
    public List<TaskModel> getTasksById(long chatId) {
        UserModel user = userRepository.findByChatId(chatId).orElseGet(()->{
            UserModel newUser = new UserModel();
            newUser.setChatId(chatId);
            return userRepository.save(newUser);
        });
        return taskRepository.findByUser(user);
    }

    @Transactional
    public List<EventModel> getEventsForDate(LocalDate date, long chatId) {
        return eventRepository.findByUserChatIdAndDate(chatId, date.toString());
    }

    @Transactional
    public List<ScheduledItem> getRoutine(long chatId) {
        List<ScheduledItem> routine = new ArrayList<>();

        routine.addAll(getEventsById(chatId));
        routine.addAll(getTasksById(chatId));

        routine.sort(Comparator.comparing(ScheduledItem::getTime));
        return routine;
    }

    @Transactional
    public List<ScheduledItem> getRoutineByDay(LocalDate date, long chatId) {
        List<ScheduledItem> routine = new ArrayList<>();

        routine.addAll(getEventsForDate(date, chatId));
        routine.addAll(getTasksForDate(date, chatId));

        routine.sort(Comparator.comparing(ScheduledItem::getTime));
        return routine;
    }

    @Transactional
    public UserModel getUserByChatId(long chatId) {
        return userRepository.findByChatId(chatId).orElse(null);
    }

    public List<EventModel> getEventsById(long chatId) {
        UserModel user = userRepository.findByChatId(chatId).orElseGet(()->{
            UserModel newUser = new UserModel();
            newUser.setChatId(chatId);
            return userRepository.save(newUser);
        });
        return eventRepository.findByUser(user);
    }
}
