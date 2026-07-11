package pedro.TeleTaskBot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import pedro.TeleTaskBot.bot.TaskBot;

@SpringBootApplication
@EnableScheduling
public class TeleTaskBotApplication {

	public static void main(String[] args) {
		SpringApplication.run(TeleTaskBotApplication.class, args);
	}

}
