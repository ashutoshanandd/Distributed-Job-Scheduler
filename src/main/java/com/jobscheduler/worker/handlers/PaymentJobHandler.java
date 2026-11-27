
package com.jobscheduler.worker.handlers;

import org.json.JSONObject;
import org.springframework.stereotype.Component;

import com.jobscheduler.job.JobType;
import com.jobscheduler.worker.ClaimedJob;
import com.jobscheduler.worker.JobHandler;
import com.jobscheduler.service.PaymentService;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class PaymentJobHandler implements JobHandler {

    private final PaymentService paymentService;

    public PaymentJobHandler(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Override
    public JobType type() {
        return JobType.PROCESS_PAYMENT;
    }

    @Override
    public void execute(ClaimedJob job) throws Exception {
        executeWithResult(job);
    }

    @Override
    public String executeWithResult(ClaimedJob job) throws Exception {

        log.info("Processing payment job={}", job.jobId());

        JSONObject payload = new JSONObject(job.payload());

        int amount = payload.getInt("amount");

        String orderJson = paymentService.createOrder(amount);

        JSONObject order = new JSONObject(orderJson);

        log.info("Razorpay order created successfully. Order ID={}",
                order.getString("id"));

        return orderJson;
    }
}
