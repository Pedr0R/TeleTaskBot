package pedro.TeleTaskBot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.UserModel;

import java.util.List;

@Repository
public interface EventRepository extends JpaRepository<EventModel, Long> {
    List<EventModel> findByUserChatIdAndDate(long chatId, String date);
    List<EventModel> findByUser(UserModel user);
}
