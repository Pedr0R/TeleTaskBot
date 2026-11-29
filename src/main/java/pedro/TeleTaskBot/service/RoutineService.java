package pedro.TeleTaskBot.service;

import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;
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
import java.util.Optional;

@Service
public class RoutineService {

    private final UserRepository userRepository;
    private final TaskRepository taskRepository;
    private final EventRepository eventRepository;

    public RoutineService(UserRepository userRepository, TaskRepository taskRepository, EventRepository eventRepository) {
        this.userRepository = userRepository;
        this.taskRepository = taskRepository;
        this.eventRepository = eventRepository;
    }

    @Transactional
    public synchronized void addWeeklyTask(long chatId, String time, String description, String day) {
        UserModel user = userRepository.findByChatId(chatId)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado para o chatId: " + chatId));

        TaskModel task = new TaskModel(time, description, day);
        task.setUser(user);

        taskRepository.save(task);
    }

    @Transactional
    public synchronized boolean removeWeeklyTask(long chatId, long taskId) {
        Optional<TaskModel> taskOpt = taskRepository.findByIdAndUserChatId(taskId, chatId);
        if (taskOpt.isEmpty()) {
            return false;
        }

        taskRepository.delete(taskOpt.get());
        return true;
    }

    @Transactional
    public synchronized void addEvent(long chatId, String date, String time, String description) {
        UserModel user = userRepository.findByChatId(chatId)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado para o chatId: " + chatId));

        EventModel event = new EventModel(date, time, description);
        event.setUser(user);
        eventRepository.save(event);
    }

    @Transactional
    public synchronized boolean removeEvent(long chatId, long eventId) {
        Optional<EventModel> eventOpt = eventRepository.findByIdAndUserChatId(eventId, chatId);
        if (eventOpt.isEmpty()) {
            return false;
        }

        eventRepository.delete(eventOpt.get());
        return true;
    }

    @Transactional
    public List<TaskModel> getTasksForDate(LocalDate date, long chatId) {
        String day = date.getDayOfWeek().name();
        return taskRepository.findByUserChatIdAndDayOfWeek(chatId, day);
    }

    @Transactional
    public List<TaskModel> getTasksById(long chatId) {
        return userRepository.findByChatId(chatId)
                .map(taskRepository::findByUser)
                .orElse(List.of());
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

    @Transactional
    public List<EventModel> getEventsById(long chatId) {
        return userRepository.findByChatId(chatId)
                .map(eventRepository::findByUser)
                .orElse(List.of());
    }
}
