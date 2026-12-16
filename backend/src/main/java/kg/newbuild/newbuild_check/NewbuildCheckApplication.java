package kg.newbuild.newbuild_check;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class NewbuildCheckApplication {

	public static void main(String[] args) {
		SpringApplication.run(NewbuildCheckApplication.class, args);
	}

}