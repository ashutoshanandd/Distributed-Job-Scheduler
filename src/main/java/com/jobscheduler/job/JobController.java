package com.jobscheduler.job;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jobscheduler.auth.AuthUser;
import com.jobscheduler.job.JobDtos.CreateJobRequest;
import com.jobscheduler.job.JobDtos.ExecutionResponse;
import com.jobscheduler.job.JobDtos.JobResponse;
import com.jobscheduler.job.JobDtos.PageResponse;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ContentDisposition;

@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;

    /** 201 for a new job, 200 if the same Idempotency-Key was already used (the existing job is returned). */
    @PostMapping
    public ResponseEntity<JobResponse> submit(
            @AuthenticationPrincipal AuthUser user,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateJobRequest request) {
        JobService.SubmitResult result = jobService.submit(user.id(), request, idempotencyKey);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(JobResponse.from(result.job()));
    }

    @GetMapping
    public PageResponse<JobResponse> list(
            @AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) JobStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(jobService.list(user.id(), status, page, size).map(JobResponse::from));
    }

    @GetMapping("/{id}")
    public JobResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return JobResponse.from(jobService.get(user.id(), id));
    }

    @GetMapping("/{id}/executions")
    public List<ExecutionResponse> executions(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return jobService.executions(user.id(), id).stream().map(ExecutionResponse::from).toList();
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> downloadPdf(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable Long id) throws IOException {

        Path filePath = jobService.getPdfPath(user.id(), id);

        String fileName = filePath.getFileName().toString();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(Files.size(filePath))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(fileName)
                                .build()
                                .toString()
                )
                .body(new FileSystemResource(filePath));
    }

    @PostMapping("/{id}/cancel")
    public JobResponse cancel(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return JobResponse.from(jobService.cancel(user.id(), id));
    }
}
