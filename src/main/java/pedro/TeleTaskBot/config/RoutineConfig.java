package pedro.TeleTaskBot.config;

import pedro.TeleTaskBot.model.Task;
import pedro.TeleTaskBot.model.SpecificTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class RoutineConfig {
    private Long chatId;
    private Map<String, List<Task>> weeklyRoutine = new HashMap<>();
    private List<SpecificTask> specificTasks = new ArrayList<>();
    private String lastReportSentDate;

    public RoutineConfig() {
    }

    public Long getChatId() {
        return chatId;
    }

    public void setChatId(Long chatId) {
        this.chatId = chatId;
    }

    public Map<String, List<Task>> getWeeklyRoutine() {
        return weeklyRoutine;
    }

    public void setWeeklyRoutine(Map<String, List<Task>> weeklyRoutine) {
        this.weeklyRoutine = weeklyRoutine;
    }

    public List<SpecificTask> getSpecificTasks() {
        return specificTasks;
    }

    public void setSpecificTasks(List<SpecificTask> specificTasks) {
        this.specificTasks = specificTasks;
    }

    public String getLastReportSentDate() {
        return lastReportSentDate;
    }

    public void setLastReportSentDate(String lastReportSentDate) {
        this.lastReportSentDate = lastReportSentDate;
    }
}
