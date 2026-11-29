package pedro.TeleTaskBot.model;

import jakarta.persistence.*;

@Entity
@Table(
        name = "daily_report_log",
        indexes = @Index(
                name = "uk_daily_report_chat_date",
                columnList = "chat_id, report_date",
                unique = true
        )
)
public class DailyReportLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "chat_id", nullable = false)
    private Long chatId;

    @Column(name = "report_date", nullable = false)
    private String reportDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DailyReportStatus status;

    @Column(name = "updated_at", nullable = false)
    private String updatedAt;

    public DailyReportLog() {
    }

    public DailyReportLog(Long chatId, String reportDate, DailyReportStatus status, String updatedAt) {
        this.chatId = chatId;
        this.reportDate = reportDate;
        this.status = status;
        this.updatedAt = updatedAt;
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

    public String getReportDate() {
        return reportDate;
    }

    public void setReportDate(String reportDate) {
        this.reportDate = reportDate;
    }

    public DailyReportStatus getStatus() {
        return status;
    }

    public void setStatus(DailyReportStatus status) {
        this.status = status;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}
