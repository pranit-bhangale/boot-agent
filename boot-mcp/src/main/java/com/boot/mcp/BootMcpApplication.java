package com.boot.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class BootMcpApplication {

	public static void main(String[] args) {
		SpringApplication.run(BootMcpApplication.class, args);
	}

}
