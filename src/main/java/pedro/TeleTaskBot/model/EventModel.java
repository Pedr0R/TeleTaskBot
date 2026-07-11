package pedro.TeleTaskBot.model;

import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;

public class EventModel {
    private String date; // Formato yyyy-MM-dd
    private String time; // Formato HH:mm
    private String description;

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
}
