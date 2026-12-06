package com.boot.authorization;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class BootAuthorization {

	public static void main(String[] args) {
		SpringApplication.run(BootAuthorization.class, args);
	}

}
