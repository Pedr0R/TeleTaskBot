package pedro.TeleTaskBot.model;
import jakarta.persistence.*;

import java.util.List;

@Entity
@Table(name = "tb_users")
public class UserModel {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private long chatId;

    public List<TaskModel> getTaskModelList() {
        return taskModelList;
    }

    public List<EventModel> getEventModelList() {
        return eventModelList;
    }

    @OneToMany(mappedBy = "user")
    private List<TaskModel> taskModelList;

    @OneToMany(mappedBy = "user")
    private List<EventModel> eventModelList;

    public UserModel () {}

    public UserModel (Long id, String nome, long chatId) {
        this.id = id;
        this.chatId = chatId;
    }

    public long getId() {
        return id;
    }

    public long getChatId() {
        return chatId;
    }

    public void setChatId(long chatId) {
        this.chatId = chatId;
    }
}
