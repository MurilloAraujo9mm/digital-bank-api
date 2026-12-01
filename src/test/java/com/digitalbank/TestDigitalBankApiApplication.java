package com.digitalbank;

import org.springframework.boot.SpringApplication;

public class TestDigitalBankApiApplication {

    public static void main(String[] args) {
        SpringApplication.from(DigitalBankApiApplication::main).with(TestcontainersConfiguration.class).run(args);
    }

}
