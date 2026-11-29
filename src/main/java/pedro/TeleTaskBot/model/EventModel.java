package pedro.TeleTaskBot.model;

import jakarta.persistence.*;

@Entity(name = "tb_events")
public class EventModel implements ScheduledItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String date; // Formato yyyy-MM-dd
    private String time; // Formato HH:mm
    private String description;

    public UserModel getUser() {
        return user;
    }

    public void setUser(UserModel user) {
        this.user = user;
    }

    public void setId(Long id) {
        this.id = id;
    }

    @ManyToOne
    @JoinColumn(name = "user_id")
    private UserModel user;

    public EventModel() {
    }

    public EventModel(String date, String time, String description) {
        this.date = date;
        this.time = time;
        this.description = description;
    }

    public String getDate() {
        return date;
    }

    public void setDate(String date) {
        this.date = date;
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

    public Long getId() {
        return id;
    }

}
