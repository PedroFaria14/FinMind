package com.lumora;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point; domain and application packages remain independent of this class. */
@SpringBootApplication
public class LumoraApplication {

    public static void main(String[] args) {
        SpringApplication.run(LumoraApplication.class, args);
    }
}
