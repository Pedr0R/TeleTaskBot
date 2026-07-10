package pedro.TeleTaskBot;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HomeController {

    @GetMapping("/")
    public String home() {
        TaskBot handler;

        return "Bot is running successfully!";
    }
}
