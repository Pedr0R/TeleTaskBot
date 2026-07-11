package pedro.TeleTaskBot.model;

public class Task {
    private String time;
    private String description;

    public Task() {
    }

    public Task(String time, String description) {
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
