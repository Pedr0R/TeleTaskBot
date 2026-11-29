package pedro.TeleTaskBot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.model.UserModel;

import java.util.List;
import java.util.Optional;

@Repository
public interface TaskRepository extends JpaRepository<TaskModel, Long> {

    List<TaskModel> findByUserChatIdAndDayOfWeek(long chatId, String dayOfWeek);

    List<TaskModel> findByUser(UserModel user);

    Optional<TaskModel> findByIdAndUserChatId(Long id, long chatId);
}
