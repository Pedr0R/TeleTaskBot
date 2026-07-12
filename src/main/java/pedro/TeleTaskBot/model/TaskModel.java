package pedro.TeleTaskBot.model;

import jakarta.persistence.*;


@Entity(name = "tb_tasks")
public class TaskModel implements ScheduledItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String time;
    private String description;

    public String getDayOfWeek() {
        return dayOfWeek;
    }

    public void setDayOfWeek(String dayOfWeek) {
        this.dayOfWeek = dayOfWeek;
    }

    private String dayOfWeek;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private UserModel user;

    public TaskModel() {
    }

    public TaskModel(String time, String description, String day) {
        this.time = time;
        this.description = description;
        this.dayOfWeek = day;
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

    public Long getId() {
        return id;
    }

    public UserModel getUser() {
        return user;
    }

    public void setUser(UserModel user) {
        this.user = user;
    }

    @Override
    public String toString() {
        return "[" + time + "] - " + description;
    }
}
