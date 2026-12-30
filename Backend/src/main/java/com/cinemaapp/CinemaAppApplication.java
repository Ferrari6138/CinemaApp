package com.cinemaapp;

import java.time.ZoneId;
import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableAsync
@EnableScheduling
public class CinemaAppApplication {
	public static void main(String[] args) {
		// Os horários das sessões são os do cinema, mesmo que o servidor esteja em outro fuso
		String fuso = System.getenv().getOrDefault("APP_FUSO", "America/Sao_Paulo");
		TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of(fuso)));
		SpringApplication.run(CinemaAppApplication.class, args);
	}
}
