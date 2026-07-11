package pedro.TeleTaskBot.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pedro.TeleTaskBot.bot.TaskBot;

@RestController
public class HomeController {

    private final TaskBot taskBot;

    public HomeController(TaskBot taskBot) {
        this.taskBot = taskBot;
    }

    @GetMapping("/")
    public String home() {
        taskBot.checkAndSendMorningReport();
        return "Bot is running successfully!";
    }
}
