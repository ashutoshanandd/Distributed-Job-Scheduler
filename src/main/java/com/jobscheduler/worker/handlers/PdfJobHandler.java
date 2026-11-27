package com.jobscheduler.worker.handlers;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobscheduler.job.JobType;
import com.jobscheduler.service.PdfService;
import com.jobscheduler.worker.ClaimedJob;
import com.jobscheduler.worker.JobHandler;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class PdfJobHandler implements JobHandler {

    private final PdfService pdfService;
    private final ObjectMapper objectMapper;

    public PdfJobHandler(
            PdfService pdfService,
            ObjectMapper objectMapper) {

        this.pdfService = pdfService;
        this.objectMapper = objectMapper;
    }

    @Override
    public JobType type() {
        return JobType.GENERATE_PDF;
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

        String title = payload.get("title");
        String heading = payload.get("heading");
        String content = payload.get("content");

        if (title == null || title.isBlank()
                || heading == null || heading.isBlank()
                || content == null || content.isBlank()) {

            throw new IllegalArgumentException(
                    "PDF payload must contain title, heading and content"
            );
        }

        String filePath = pdfService.generatePdf(
                job.jobId(),
                title,
                heading,
                content
        );

        Map<String, String> result = Map.of(
                "filePath", filePath,
                "fileName", "job-" + job.jobId() + ".pdf",
                "status", "SUCCESS"
        );

        return objectMapper.writeValueAsString(result);
    }
}