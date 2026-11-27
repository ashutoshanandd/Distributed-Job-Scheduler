package com.jobscheduler.service;

public
record PaymentVerificationRequest(
        String razorpay_order_id,
        String razorpay_payment_id,
        String razorpay_signature
) {}