package pedro.TeleTaskBot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import pedro.TeleTaskBot.model.ApprovalStatus;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.model.UserRole;
import pedro.TeleTaskBot.repository.UserRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserAccessServiceTest {

    private static final long MASTER_CHAT_ID = 1000L;
    private static final long USER_A_CHAT_ID = 2001L;

    @Mock
    private UserRepository userRepository;

    private Map<Long, UserModel> store;
    private AtomicLong idSeq;

    @BeforeEach
    void setUp() {
        store = new ConcurrentHashMap<>();
        idSeq = new AtomicLong(1L);

        lenient().when(userRepository.findByChatId(anyLong())).thenAnswer(inv -> {
            long chatId = inv.getArgument(0);
            return Optional.ofNullable(store.get(chatId));
        });

        lenient().when(userRepository.saveAndFlush(any(UserModel.class))).thenAnswer(inv -> {
            UserModel user = inv.getArgument(0);
            if (user.getId() == null) {
                user.setId(idSeq.getAndIncrement());
            }
            store.put(user.getChatId(), user);
            return user;
        });

        lenient().when(userRepository.findAllByOrderByIdAsc()).thenAnswer(inv -> new ArrayList<>(store.values()));
    }

    @Test
    void bootstrapMasterDeveCriarMasterAprovadoDeFormaIdempotente() {
        UserAccessService service = new UserAccessService(userRepository, String.valueOf(MASTER_CHAT_ID));

        Optional<UserModel> first = service.bootstrapMasterUser();
        Optional<UserModel> second = service.bootstrapMasterUser();

        assertTrue(first.isPresent());
        assertTrue(second.isPresent());
        assertEquals(MASTER_CHAT_ID, first.get().getChatId());
        assertEquals(UserRole.MASTER, first.get().getRole());
        assertEquals(ApprovalStatus.APPROVED, first.get().getStatus());
        assertEquals(1, store.size(), "Bootstrap idempotente não deve duplicar o MASTER");
    }

    @Test
    void bootstrapMasterDevePromoverUsuarioExistenteParaMasterAprovado() {
        UserModel existing = new UserModel(MASTER_CHAT_ID, "Pedro", UserRole.USER, ApprovalStatus.PENDING);
        existing.setId(1L);
        store.put(MASTER_CHAT_ID, existing);

        UserAccessService service = new UserAccessService(userRepository, String.valueOf(MASTER_CHAT_ID));
        Optional<UserModel> result = service.bootstrapMasterUser();

        assertTrue(result.isPresent());
        assertEquals(UserRole.MASTER, result.get().getRole());
        assertEquals(ApprovalStatus.APPROVED, result.get().getStatus());
        assertEquals("Pedro", result.get().getDisplayName());
    }

    @Test
    void semMasterConfiguradoDeveOperarEmFailSafeBloqueandoAcessos() {
        UserAccessService service = new UserAccessService(userRepository, "");

        assertFalse(service.isMasterConfigured());
        assertTrue(service.bootstrapMasterUser().isEmpty());

        // Mesmo que exista um usuário aprovado no banco, sem MASTER configurado o acesso é bloqueado
        UserModel preApproved = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.APPROVED);
        preApproved.setId(1L);
        store.put(USER_A_CHAT_ID, preApproved);

        UserAccessService.AccessCheckResult check = service.checkOrRegisterUser(USER_A_CHAT_ID, "Alice");
        assertFalse(check.accessAllowed());
        assertFalse(service.isApproved(USER_A_CHAT_ID));
        assertFalse(service.isMaster(USER_A_CHAT_ID));
    }

    @Test
    void usuarioDesconhecidoDeveSerCadastradoComoUserPendingSemDuplicar() {
        UserAccessService service = new UserAccessService(userRepository, String.valueOf(MASTER_CHAT_ID));
        service.bootstrapMasterUser();

        UserAccessService.AccessCheckResult first = service.checkOrRegisterUser(USER_A_CHAT_ID, "Alice");
        assertTrue(first.newlyCreated());
        assertFalse(first.accessAllowed());
        assertEquals(UserRole.USER, first.user().getRole());
        assertEquals(ApprovalStatus.PENDING, first.user().getStatus());

        UserAccessService.AccessCheckResult second = service.checkOrRegisterUser(USER_A_CHAT_ID, "Alice");
        assertFalse(second.newlyCreated());
        assertFalse(second.accessAllowed());
        assertEquals(2, store.size(), "Deve existir apenas MASTER e Alice no banco");
    }

    @Test
    void chamadasConcorrentesParaMesmoChatIdNaoDevemDuplicarUsuario() throws Exception {
        UserAccessService service = new UserAccessService(userRepository, String.valueOf(MASTER_CHAT_ID));
        service.bootstrapMasterUser();

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(threads);
        List<UserAccessService.AccessCheckResult> results = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    startGate.await();
                    results.add(service.checkOrRegisterUser(USER_A_CHAT_ID, "Alice"));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneGate.countDown();
                }
            });
        }

        startGate.countDown();
        assertTrue(doneGate.await(10, TimeUnit.SECONDS));
        pool.shutdown();

        long createdCount = results.stream().filter(UserAccessService.AccessCheckResult::newlyCreated).count();
        assertEquals(1, createdCount, "Apenas uma thread deve criar o registro PENDING");
        assertEquals(2, store.size());
    }

    @Test
    void deveTratarDataIntegrityViolationDeFormaIdempotente() {
        UserRepository conflictingRepo = mock(UserRepository.class);
        UserModel existing = new UserModel(USER_A_CHAT_ID, "Alice", UserRole.USER, ApprovalStatus.PENDING);
        existing.setId(5L);

        when(conflictingRepo.findByChatId(USER_A_CHAT_ID))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(conflictingRepo.saveAndFlush(any(UserModel.class)))
                .thenThrow(new DataIntegrityViolationException("UNIQUE constraint failed: tb_users.chat_id"));

        UserAccessService service = new UserAccessService(conflictingRepo, String.valueOf(MASTER_CHAT_ID));
        UserAccessService.AccessCheckResult result = service.checkOrRegisterUser(USER_A_CHAT_ID, "Alice");

        assertFalse(result.newlyCreated());
        assertFalse(result.accessAllowed());
        assertEquals(USER_A_CHAT_ID, result.user().getChatId());
    }

    @Test
    void apenasMasterPodeAprovarBloquearEListarUsuarios() {
        UserAccessService service = new UserAccessService(userRepository, String.valueOf(MASTER_CHAT_ID));
        service.bootstrapMasterUser();
        service.checkOrRegisterUser(USER_A_CHAT_ID, "Alice");

        // MASTER aprova Alice
        UserAccessService.AdminActionResult approveResult = service.approveUser(MASTER_CHAT_ID, USER_A_CHAT_ID);
        assertTrue(approveResult.isSuccess());
        assertEquals(ApprovalStatus.APPROVED, store.get(USER_A_CHAT_ID).getStatus());
        assertTrue(service.isApproved(USER_A_CHAT_ID));

        // Alice (USER + APPROVED) não consegue aprovar, bloquear nem listar
        assertEquals(UserAccessService.AdminActionStatus.FORBIDDEN,
                service.approveUser(USER_A_CHAT_ID, 3000L).status());
        assertEquals(UserAccessService.AdminActionStatus.FORBIDDEN,
                service.blockUser(USER_A_CHAT_ID, MASTER_CHAT_ID).status());
        assertThrows(SecurityException.class, () -> service.listAllUsers(USER_A_CHAT_ID));

        // MASTER consegue listar
        assertEquals(2, service.listAllUsers(MASTER_CHAT_ID).size());

        // MASTER não pode bloquear a si mesmo
        assertEquals(UserAccessService.AdminActionStatus.CANNOT_BLOCK_MASTER,
                service.blockUser(MASTER_CHAT_ID, MASTER_CHAT_ID).status());

        // MASTER consegue bloquear Alice
        UserAccessService.AdminActionResult blockResult = service.blockUser(MASTER_CHAT_ID, USER_A_CHAT_ID);
        assertTrue(blockResult.isSuccess());
        assertEquals(ApprovalStatus.BLOCKED, store.get(USER_A_CHAT_ID).getStatus());
        assertFalse(service.isApproved(USER_A_CHAT_ID));
    }
}
