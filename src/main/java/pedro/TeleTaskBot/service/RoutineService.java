package pedro.TeleTaskBot.service;

import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.ScheduledItem;
import pedro.TeleTaskBot.model.ScheduledItemType;
import pedro.TeleTaskBot.model.TaskEventAction;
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
    private final TaskEventHistoryService taskEventHistoryService;

    public RoutineService(UserRepository userRepository,
                          TaskRepository taskRepository,
                          EventRepository eventRepository,
                          TaskEventHistoryService taskEventHistoryService) {
        this.userRepository = userRepository;
        this.taskRepository = taskRepository;
        this.eventRepository = eventRepository;
        this.taskEventHistoryService = taskEventHistoryService;
    }

    @Transactional
    public synchronized void addWeeklyTask(long chatId, String time, String description, String day) {
        UserModel user = userRepository.findByChatId(chatId)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado para o chatId: " + chatId));

        TaskModel task = new TaskModel(time, description, day);
        task.setUser(user);

        TaskModel saved = taskRepository.save(task);
        long itemId = (saved != null && saved.getId() != null) ? saved.getId() : 0L;
        taskEventHistoryService.recordLifecycleEvent(
                chatId, ScheduledItemType.ROUTINE, itemId, description, TaskEventAction.CREATED, null);
    }

    @Transactional
    public synchronized boolean removeWeeklyTask(long chatId, long taskId) {
        Optional<TaskModel> taskOpt = taskRepository.findByIdAndUserChatId(taskId, chatId);
        if (taskOpt.isEmpty()) {
            return false;
        }

        TaskModel task = taskOpt.get();
        String snapshot = task.getDescription();
        taskRepository.delete(task);
        taskEventHistoryService.recordLifecycleEvent(
                chatId, ScheduledItemType.ROUTINE, taskId, snapshot, TaskEventAction.DELETED, null);
        return true;
    }

    @Transactional
    public synchronized void addEvent(long chatId, String date, String time, String description) {
        UserModel user = userRepository.findByChatId(chatId)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado para o chatId: " + chatId));

        EventModel event = new EventModel(date, time, description);
        event.setUser(user);

        EventModel saved = eventRepository.save(event);
        long itemId = (saved != null && saved.getId() != null) ? saved.getId() : 0L;
        taskEventHistoryService.recordLifecycleEvent(
                chatId, ScheduledItemType.AGENDA, itemId, description, TaskEventAction.CREATED, null);
    }

    @Transactional
    public synchronized boolean removeEvent(long chatId, long eventId) {
        Optional<EventModel> eventOpt = eventRepository.findByIdAndUserChatId(eventId, chatId);
        if (eventOpt.isEmpty()) {
            return false;
        }

        EventModel event = eventOpt.get();
        String snapshot = event.getDescription();
        eventRepository.delete(event);
        taskEventHistoryService.recordLifecycleEvent(
                chatId, ScheduledItemType.AGENDA, eventId, snapshot, TaskEventAction.DELETED, null);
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
