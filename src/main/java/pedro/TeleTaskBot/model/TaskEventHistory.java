package pedro.TeleTaskBot.model;

import jakarta.persistence.*;

@Entity
@Table(name = "task_event_history")
public class TaskEventHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "chat_id", nullable = false)
    private Long chatId;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false)
    private ScheduledItemType itemType;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "description_snapshot", nullable = false)
    private String descriptionSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TaskEventAction action;

    @Column(name = "occurred_at", nullable = false)
    private String occurredAt;

    @Column(name = "notes")
    private String notes;

    @Column(name = "idempotency_key", unique = true)
    private String idempotencyKey;

    public TaskEventHistory() {
    }

    public TaskEventHistory(Long chatId,
                            ScheduledItemType itemType,
                            Long itemId,
                            String descriptionSnapshot,
                            TaskEventAction action,
                            String occurredAt,
                            String notes,
                            String idempotencyKey) {
        this.chatId = chatId;
        this.itemType = itemType;
        this.itemId = itemId;
        this.descriptionSnapshot = descriptionSnapshot;
        this.action = action;
        this.occurredAt = occurredAt;
        this.notes = notes;
        this.idempotencyKey = idempotencyKey;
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

    public ScheduledItemType getItemType() {
        return itemType;
    }

    public void setItemType(ScheduledItemType itemType) {
        this.itemType = itemType;
    }

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public String getDescriptionSnapshot() {
        return descriptionSnapshot;
    }

    public void setDescriptionSnapshot(String descriptionSnapshot) {
        this.descriptionSnapshot = descriptionSnapshot;
    }

    public TaskEventAction getAction() {
        return action;
    }

    public void setAction(TaskEventAction action) {
        this.action = action;
    }

    public String getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(String occurredAt) {
        this.occurredAt = occurredAt;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }
}
