package com.example.batch;

import com.example.batch.shared.batch.JobExecutionCommand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class BatchApplication {

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(
                SpringApplication.run(BatchApplication.class, JobExecutionCommand.launchArguments(args))));
    }
}
