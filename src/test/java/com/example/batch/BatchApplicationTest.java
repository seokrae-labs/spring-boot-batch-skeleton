package com.example.batch;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
class BatchApplicationTest {

    @Autowired
    private DataSource dataSource;

    @Test
    void createsJobRepositoryTables() {
        var tables = JdbcClient.create(dataSource)
                .sql("select table_name from information_schema.tables where table_name like 'BATCH\\_%'")
                .query(String.class)
                .list();

        assertThat(tables).contains("BATCH_JOB_INSTANCE", "BATCH_JOB_EXECUTION", "BATCH_STEP_EXECUTION");
    }
}
