package pedro.TeleTaskBot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pedro.TeleTaskBot.model.ApprovalStatus;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.model.UserRole;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<UserModel, Long> {

    Optional<UserModel> findByChatId(long chatId);

    List<UserModel> findByStatus(ApprovalStatus status);

    List<UserModel> findByRoleAndStatus(UserRole role, ApprovalStatus status);

    List<UserModel> findAllByOrderByIdAsc();
}
