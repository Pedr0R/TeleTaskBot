package pedro.TeleTaskBot.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import pedro.TeleTaskBot.service.UserAccessService;

@Component
public class MasterUserBootstrap implements ApplicationRunner {

    private final UserAccessService userAccessService;

    public MasterUserBootstrap(UserAccessService userAccessService) {
        this.userAccessService = userAccessService;
    }

    @Override
    public void run(ApplicationArguments args) {
        userAccessService.bootstrapMasterUser();
    }
}
