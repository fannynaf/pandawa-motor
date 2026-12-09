package com.pandawamotor.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PandawaBackendApplication {
    public static void main(String[] args) {
        SpringApplication.run(PandawaBackendApplication.class, args);
    }
}
