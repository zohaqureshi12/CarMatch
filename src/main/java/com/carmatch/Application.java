package com.carmatch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.TimeZone;

@SpringBootApplication
@EnableAsync
public class Application {
	public static void main(String[] args) {
		// Same clock as production. Also, Windows can report India as "Asia/Calcutta",
		// a legacy name that the postgres image rejects at connection time.
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
		ApplicationContext context = SpringApplication.run(Application.class, args);
	}
}