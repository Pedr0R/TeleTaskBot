package pedro.TeleTaskBot.model;

import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

public class TaskModel {
    private String time;
    private String description;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private UserModel user;

    public TaskModel() {
    }

    public TaskModel(String time, String description) {
        this.time = time;
        this.description = description;
    }

    public String getTime() {
        return time;
    }

    public void setTime(String time) {
        this.time = time;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public String toString() {
        return "[" + time + "] - " + description;
    }
}
