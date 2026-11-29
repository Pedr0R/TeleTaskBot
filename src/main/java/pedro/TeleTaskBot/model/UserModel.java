package pedro.TeleTaskBot.model;

import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;

import java.util.List;

@Entity
@Table(name = "tb_users")
public class UserModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "chat_id", unique = true, nullable = false)
    private Long chatId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'USER'")
    private UserRole role = UserRole.USER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'PENDING'")
    private ApprovalStatus status = ApprovalStatus.PENDING;

    @Column(name = "display_name")
    private String displayName;

    @OneToMany(mappedBy = "user")
    private List<TaskModel> taskModelList;

    @OneToMany(mappedBy = "user")
    private List<EventModel> eventModelList;

    public UserModel() {
    }

    public UserModel(Long chatId, String displayName, UserRole role, ApprovalStatus status) {
        this.chatId = chatId;
        this.displayName = displayName;
        this.role = role != null ? role : UserRole.USER;
        this.status = status != null ? status : ApprovalStatus.PENDING;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getChatId() {
        return chatId;
    }

    public void setChatId(Long chatId) {
        this.chatId = chatId;
    }

    public UserRole getRole() {
        return role;
    }

    public void setRole(UserRole role) {
        this.role = role;
    }

    public ApprovalStatus getStatus() {
        return status;
    }

    public void setStatus(ApprovalStatus status) {
        this.status = status;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public List<TaskModel> getTaskModelList() {
        return taskModelList;
    }

    public List<EventModel> getEventModelList() {
        return eventModelList;
    }

    public boolean isMaster() {
        return this.role == UserRole.MASTER;
    }

    public boolean isApproved() {
        return this.status == ApprovalStatus.APPROVED;
    }
}
