package com.example.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.batch.jdbc.autoconfigure.BatchDataSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

class DatabaseInitializationTest {

    @TempDir
    private Path directory;

    @Test
    void createsNothingInNonEmbeddedDatabasesByDefault() {
        try (var context = run()) {
            Databases databases = context.getBean(Databases.class);

            assertThat(tables(databases.business())).isEmpty();
            assertThat(tables(databases.jobRepository())).isEmpty();
        }
    }

    @Test
    void createsJobRepositoryTablesWithLocalProfile() {
        try (var context = run("local")) {
            Databases databases = context.getBean(Databases.class);

            assertThat(tables(databases.jobRepository())).contains("BATCH_JOB_INSTANCE");
        }
    }

    private ConfigurableApplicationContext run(String... profiles) {
        return new SpringApplicationBuilder(BatchApplication.class, DatabasesConfig.class)
                .profiles(profiles)
                .run(
                        "--spring.datasource.url=jdbc:h2:file:" + directory.resolve("business"),
                        "--batch.job-repository.datasource.url=jdbc:h2:file:" + directory.resolve("job-repository"));
    }

    private static List<String> tables(DataSource source) {
        return JdbcClient.create(source)
                .sql("select table_name from information_schema.tables where table_schema = 'PUBLIC'")
                .query(String.class)
                .list();
    }

    record Databases(DataSource business, DataSource jobRepository) {
    }

    @Configuration(proxyBeanMethods = false)
    static class DatabasesConfig {

        @Bean
        Databases databases(DataSource business, @BatchDataSource DataSource jobRepository) {
            return new Databases(business, jobRepository);
        }
    }
}
