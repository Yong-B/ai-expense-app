package com.example.spendlog;

import org.springframework.boot.SpringApplication;

public class TestSpendlogApplication {

	public static void main(String[] args) {
		SpringApplication.from(SpendlogApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
