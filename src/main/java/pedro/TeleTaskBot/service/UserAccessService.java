package pedro.TeleTaskBot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import pedro.TeleTaskBot.model.ApprovalStatus;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.model.UserRole;
import pedro.TeleTaskBot.repository.UserRepository;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class UserAccessService {

    private static final Logger log = LoggerFactory.getLogger(UserAccessService.class);

    private final UserRepository userRepository;
    private final Long masterChatId;
    private final ConcurrentHashMap<Long, Object> registrationLocks = new ConcurrentHashMap<>();

    public UserAccessService(
            UserRepository userRepository,
            @Value("${telegram.bot.master-chat-id:}") String masterChatIdRaw) {
        this.userRepository = userRepository;
        this.masterChatId = parseMasterChatId(masterChatIdRaw);
    }

    private Long parseMasterChatId(String raw) {
        if (raw == null || raw.isBlank()) {
            log.warn("telegram.bot.master-chat-id (TELEGRAM_MASTER_CHAT_ID) não configurado. " +
                    "O bot operará em modo fail-safe bloqueando acessos por padrão.");
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            log.error("Valor inválido para telegram.bot.master-chat-id: '{}'. " +
                    "O bot operará em modo fail-safe bloqueando acessos por padrão.", raw);
            return null;
        }
    }

    public boolean isMasterConfigured() {
        return masterChatId != null;
    }

    public Optional<Long> getMasterChatId() {
        return Optional.ofNullable(masterChatId);
    }

    /**
     * Garante de forma idempotente que o chatId do MASTER configurado exista em tb_users
     * com papel MASTER e status APPROVED.
     */
    public Optional<UserModel> bootstrapMasterUser() {
        if (masterChatId == null) {
            log.warn("Bootstrap do MASTER ignorado: TELEGRAM_MASTER_CHAT_ID não configurado.");
            return Optional.empty();
        }

        Object lock = registrationLocks.computeIfAbsent(masterChatId, k -> new Object());
        synchronized (lock) {
            Optional<UserModel> existingOpt = userRepository.findByChatId(masterChatId);
            if (existingOpt.isPresent()) {
                UserModel existing = existingOpt.get();
                boolean changed = false;
                if (existing.getRole() != UserRole.MASTER) {
                    existing.setRole(UserRole.MASTER);
                    changed = true;
                }
                if (existing.getStatus() != ApprovalStatus.APPROVED) {
                    existing.setStatus(ApprovalStatus.APPROVED);
                    changed = true;
                }
                if (existing.getDisplayName() == null || existing.getDisplayName().isBlank()) {
                    existing.setDisplayName("Master");
                    changed = true;
                }
                if (changed) {
                    existing = userRepository.saveAndFlush(existing);
                    log.info("Usuário MASTER atualizado para MASTER/APPROVED (chatId={}).", masterChatId);
                } else {
                    log.info("Usuário MASTER já configurado (chatId={}).", masterChatId);
                }
                return Optional.of(existing);
            }

            UserModel master = new UserModel(masterChatId, "Master", UserRole.MASTER, ApprovalStatus.APPROVED);
            try {
                UserModel saved = userRepository.saveAndFlush(master);
                log.info("Usuário MASTER criado via bootstrap (chatId={}).", masterChatId);
                return Optional.of(saved);
            } catch (DataIntegrityViolationException e) {
                log.warn("Concorrência detectada no bootstrap do MASTER (chatId={}); recarregando registro.", masterChatId);
                return userRepository.findByChatId(masterChatId);
            }
        }
    }

    /**
     * Avalia o acesso de um usuário do Telegram. Se desconhecido, cadastra de forma idempotente
     * como USER + PENDING sem duplicar registros mesmo sob chamadas concorrentes.
     */
    public AccessCheckResult checkOrRegisterUser(long chatId, String displayName) {
        String normalizedName = normalizeDisplayName(displayName, chatId);
        Object lock = registrationLocks.computeIfAbsent(chatId, k -> new Object());

        synchronized (lock) {
            Optional<UserModel> existingOpt = userRepository.findByChatId(chatId);
            if (existingOpt.isPresent()) {
                UserModel user = existingOpt.get();
                if (shouldUpdateDisplayName(user.getDisplayName(), normalizedName)) {
                    user.setDisplayName(normalizedName);
                    user = userRepository.saveAndFlush(user);
                }
                boolean allowed = isMasterConfigured() && user.isApproved();
                return new AccessCheckResult(user, false, allowed);
            }

            UserModel newUser = new UserModel(chatId, normalizedName, UserRole.USER, ApprovalStatus.PENDING);
            try {
                UserModel saved = userRepository.saveAndFlush(newUser);
                log.info("Novo usuário cadastrado como PENDING: chatId={}, displayName='{}'", chatId, normalizedName);
                return new AccessCheckResult(saved, true, false);
            } catch (DataIntegrityViolationException e) {
                log.warn("Inserção concorrente detectada para chatId={}; reutilizando registro existente.", chatId);
                UserModel fetched = userRepository.findByChatId(chatId)
                        .orElseThrow(() -> e);
                boolean allowed = isMasterConfigured() && fetched.isApproved();
                return new AccessCheckResult(fetched, false, allowed);
            }
        }
    }

    public boolean isMaster(long chatId) {
        if (!isMasterConfigured()) {
            return false;
        }
        return userRepository.findByChatId(chatId)
                .map(user -> user.isMaster() && user.isApproved())
                .orElse(false);
    }

    public boolean isApproved(long chatId) {
        if (!isMasterConfigured()) {
            return false;
        }
        return userRepository.findByChatId(chatId)
                .map(UserModel::isApproved)
                .orElse(false);
    }

    public List<UserModel> listAllUsers(long requesterChatId) {
        if (!isMaster(requesterChatId)) {
            throw new SecurityException("Comando restrito ao administrador (MASTER).");
        }
        return userRepository.findAllByOrderByIdAsc();
    }

    public AdminActionResult approveUser(long requesterChatId, long targetChatId) {
        if (!isMaster(requesterChatId)) {
            return new AdminActionResult(AdminActionStatus.FORBIDDEN, null,
                    "🚫 Comando restrito ao administrador (MASTER).");
        }

        Optional<UserModel> targetOpt = userRepository.findByChatId(targetChatId);
        if (targetOpt.isEmpty()) {
            return new AdminActionResult(AdminActionStatus.USER_NOT_FOUND, null,
                    "⚠️ Usuário com Chat ID " + targetChatId + " não encontrado.");
        }

        UserModel target = targetOpt.get();
        target.setStatus(ApprovalStatus.APPROVED);
        UserModel saved = userRepository.saveAndFlush(target);
        log.info("Usuário chatId={} aprovado pelo MASTER chatId={}.", targetChatId, requesterChatId);
        return new AdminActionResult(AdminActionStatus.SUCCESS, saved,
                "✅ Usuário " + safeLabel(saved) + " (" + targetChatId + ") aprovado com sucesso!");
    }

    public AdminActionResult blockUser(long requesterChatId, long targetChatId) {
        if (!isMaster(requesterChatId)) {
            return new AdminActionResult(AdminActionStatus.FORBIDDEN, null,
                    "🚫 Comando restrito ao administrador (MASTER).");
        }

        if (requesterChatId == targetChatId) {
            return new AdminActionResult(AdminActionStatus.CANNOT_BLOCK_MASTER, null,
                    "⚠️ Não é permitido bloquear o próprio usuário MASTER.");
        }

        Optional<UserModel> targetOpt = userRepository.findByChatId(targetChatId);
        if (targetOpt.isEmpty()) {
            return new AdminActionResult(AdminActionStatus.USER_NOT_FOUND, null,
                    "⚠️ Usuário com Chat ID " + targetChatId + " não encontrado.");
        }

        UserModel target = targetOpt.get();
        if (target.isMaster()) {
            return new AdminActionResult(AdminActionStatus.CANNOT_BLOCK_MASTER, target,
                    "⚠️ Não é permitido bloquear um usuário com papel MASTER.");
        }

        target.setStatus(ApprovalStatus.BLOCKED);
        UserModel saved = userRepository.saveAndFlush(target);
        log.info("Usuário chatId={} bloqueado pelo MASTER chatId={}.", targetChatId, requesterChatId);
        return new AdminActionResult(AdminActionStatus.SUCCESS, saved,
                "🚫 Usuário " + safeLabel(saved) + " (" + targetChatId + ") bloqueado com sucesso!");
    }

    public List<UserModel> getMasterUsers() {
        if (!isMasterConfigured()) {
            return List.of();
        }
        return userRepository.findByRoleAndStatus(UserRole.MASTER, ApprovalStatus.APPROVED);
    }

    public List<UserModel> getApprovedUsers() {
        if (!isMasterConfigured()) {
            return List.of();
        }
        return userRepository.findByStatus(ApprovalStatus.APPROVED);
    }

    private String normalizeDisplayName(String displayName, long chatId) {
        if (displayName == null || displayName.isBlank()) {
            return "Usuário " + chatId;
        }
        return displayName.trim();
    }

    private boolean shouldUpdateDisplayName(String currentName, String incomingName) {
        if (incomingName == null || incomingName.isBlank()) {
            return false;
        }
        if (currentName == null || currentName.isBlank() || "Master".equals(currentName)) {
            return !incomingName.startsWith("Usuário ");
        }
        return !currentName.equals(incomingName) && !incomingName.startsWith("Usuário ");
    }

    private String safeLabel(UserModel user) {
        return (user.getDisplayName() != null && !user.getDisplayName().isBlank())
                ? user.getDisplayName()
                : "Usuário " + user.getChatId();
    }

    public record AccessCheckResult(UserModel user, boolean newlyCreated, boolean accessAllowed) {
    }

    public enum AdminActionStatus {
        SUCCESS,
        FORBIDDEN,
        USER_NOT_FOUND,
        CANNOT_BLOCK_MASTER
    }

    public record AdminActionResult(AdminActionStatus status, UserModel targetUser, String message) {
        public boolean isSuccess() {
            return status == AdminActionStatus.SUCCESS;
        }
    }
}
