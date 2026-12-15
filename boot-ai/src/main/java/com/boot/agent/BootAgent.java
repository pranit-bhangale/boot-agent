package com.boot.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class BootAgent {

    static void main(String[] args) {
        SpringApplication.run(BootAgent.class, args);
    }

}
