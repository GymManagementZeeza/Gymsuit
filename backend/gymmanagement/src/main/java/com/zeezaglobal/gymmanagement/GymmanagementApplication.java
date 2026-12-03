package com.zeezaglobal.gymmanagement;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class GymmanagementApplication {

	/** The business runs on Indian time; every LocalDate/LocalDateTime.now() and cron follows it. */
	public static final String APP_TIME_ZONE = "Asia/Kolkata";

	public static void main(String[] args) {
		// Set before Spring starts so schedulers, Jackson and JDBC all see IST,
		// whatever the host or container (Alpine images default to UTC).
		TimeZone.setDefault(TimeZone.getTimeZone(APP_TIME_ZONE));
		SpringApplication.run(GymmanagementApplication.class, args);
	}

}
