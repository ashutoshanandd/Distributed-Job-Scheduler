package com.jobscheduler.service;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payment")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    // Create Razorpay Order
    @PostMapping("/create-order")
    public String createOrder(@RequestParam int amount) throws Exception {
        return paymentService.createOrder(amount);
    }

    // Verify Razorpay Payment
    @PostMapping("/verify")
    public ResponseEntity<String> verifyPayment(
            @RequestBody PaymentVerificationRequest request
    ) throws Exception {

        boolean verified = paymentService.verifyPayment(
                request.razorpay_order_id(),
                request.razorpay_payment_id(),
                request.razorpay_signature()
        );

        if (verified) {
            return ResponseEntity.ok("Payment verified successfully");
        }

        return ResponseEntity.badRequest()
                .body("Invalid payment signature");
    }
}