package com.boot.analytics;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class BootAnalytics {

    static void main(String[] args) {
        SpringApplication.run(BootAnalytics.class, args);
    }
}
