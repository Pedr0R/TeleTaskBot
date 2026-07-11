package pedro.TeleTaskBot.model;
import jakarta.persistence.*;

import java.util.List;

@Entity
@Table(name = "tb_users")
public class UserModel {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String nome;
    private String chatId;

    @OneToMany(mappedBy = "user")
    private List<TaskModel> taskModelList;

    @OneToMany(mappedBy = "user")
    private List<EventModel> eventModelList;

    public UserModel () {}

    public UserModel (Long id, String nome, String chatId) {
        this.id = id;
        this.nome = nome;
        this.chatId = chatId;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getChatId() {
        return chatId;
    }

    public void setChatId(String chatId) {
        this.chatId = chatId;
    }
}
