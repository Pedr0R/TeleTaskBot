package pedro.TeleTaskBot.config;

import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.model.EventModel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class RoutineConfig {
    private Long chatId;
    private Map<String, List<TaskModel>> weeklyRoutine = new HashMap<>();
    private List<EventModel> eventModels = new ArrayList<>();
    private String lastReportSentDate;

    public RoutineConfig() {
    }

    public Long getChatId() {
        return chatId;
    }

    public void setChatId(Long chatId) {
        this.chatId = chatId;
    }

    public Map<String, List<TaskModel>> getWeeklyRoutine() {
        return weeklyRoutine;
    }

    public void setWeeklyRoutine(Map<String, List<TaskModel>> weeklyRoutine) {
        this.weeklyRoutine = weeklyRoutine;
    }

    public List<EventModel> getSpecificTasks() {
        return eventModels;
    }

    public void setSpecificTasks(List<EventModel> eventModels) {
        this.eventModels = eventModels;
    }

    public String getLastReportSentDate() {
        return lastReportSentDate;
    }

    public void setLastReportSentDate(String lastReportSentDate) {
        this.lastReportSentDate = lastReportSentDate;
    }
}
