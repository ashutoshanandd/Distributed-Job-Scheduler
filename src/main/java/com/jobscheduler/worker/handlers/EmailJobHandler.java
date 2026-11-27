package com.jobscheduler.worker.handlers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.jobscheduler.job.JobType;
import com.jobscheduler.service.EmailService;
import com.jobscheduler.worker.ClaimedJob;
import com.jobscheduler.worker.JobHandler;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class EmailJobHandler implements JobHandler {

    private final EmailService emailService;
    private final ObjectMapper objectMapper;

    public EmailJobHandler(
            EmailService emailService,
            ObjectMapper objectMapper) {

        this.emailService = emailService;
        this.objectMapper = objectMapper;
    }

    @Override
    public JobType type() {
        return JobType.SEND_EMAIL;
    }

    @Override
    public void execute(ClaimedJob job) throws Exception {
        executeWithResult(job);
    }

    @Override
    public String executeWithResult(ClaimedJob job) throws Exception {

        Map<String, String> payload =
                objectMapper.readValue(
                        job.payload(),
                        new TypeReference<Map<String, String>>() {}
                );

        String to = payload.get("to");
        String subject = payload.get("subject");
        String body = payload.get("body");

        if (to == null || to.isBlank()
                || subject == null || subject.isBlank()
                || body == null) {

            throw new IllegalArgumentException(
                    "Email payload must contain to, subject and body"
            );
        }

        // Send email
        emailService.sendEmail(to, subject, body);

        // Return valid JSON execution result
        Map<String, String> result = Map.of(
                "recipient", to,
                "subject", subject,
                "status", "SUCCESS"
        );

        return objectMapper.writeValueAsString(result);
    }
}