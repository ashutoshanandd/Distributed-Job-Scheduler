package com.jobscheduler.service;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class EmailController {

    private final EmailService emailService;

    public EmailController(EmailService emailService) {
        this.emailService = emailService;
    }

    @PostMapping("/test-email")
    public String testEmail(@RequestBody EmailRequest request) {

        emailService.sendEmail(
                request.to(),
                request.subject(),
                request.body()
        );

        return "Email sent successfully!";
    }

    public record EmailRequest(
            String to,
            String subject,
            String body
    ) {}
}