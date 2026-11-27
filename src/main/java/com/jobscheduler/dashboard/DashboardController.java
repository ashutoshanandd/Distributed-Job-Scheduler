package com.jobscheduler.dashboard;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jobscheduler.auth.AuthUser;
import com.jobscheduler.job.JobDtos.ExecutionResponse;
import com.jobscheduler.job.JobDtos.JobResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboard;

    @GetMapping("/summary")
    public DashboardService.Summary summary(@AuthenticationPrincipal AuthUser user) {
        return dashboard.summary(user.id());
    }

    @GetMapping("/recent-failures")
    public List<ExecutionResponse> recentFailures(@AuthenticationPrincipal AuthUser user,
                                                  @RequestParam(defaultValue = "20") int limit) {
        return dashboard.recentFailures(user.id(), limit).stream().map(ExecutionResponse::from).toList();
    }

    @GetMapping("/upcoming")
    public List<JobResponse> upcoming(@AuthenticationPrincipal AuthUser user,
                                      @RequestParam(defaultValue = "20") int limit) {
        return dashboard.upcoming(user.id(), limit).stream().map(JobResponse::from).toList();
    }
}
