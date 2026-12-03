package com.hotelhub.housekeeping.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "spring.flyway.enabled", havingValue = "false")
public class HousekeepingSchemaInitializer implements CommandLineRunner {

    private final DataSource dataSource;

    @Override
    public void run(String... args) {
        // Hibernate's update mode leaves existing enum CHECK constraints unchanged.
        new ResourceDatabasePopulator(
                new ClassPathResource("db/migration/V4__housekeeping_minibar_and_cleaning.sql"))
                .execute(dataSource);
    }
}
