package com.hotelhub;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJpaRepositories(basePackages = "com.hotelhub")
public class HotelHubApplication {

	public static void main(String[] args) {
		SpringApplication.run(HotelHubApplication.class, args);
	}

}

