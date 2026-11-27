package com.jobscheduler.service;

import org.json.JSONObject;
import org.springframework.stereotype.Service;

import com.jobscheduler.config.RazorpayConfig;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.Utils;

@Service
public class PaymentService {

    private final RazorpayConfig razorpayConfig;

    public PaymentService(RazorpayConfig razorpayConfig) {
        this.razorpayConfig = razorpayConfig;
    }

    // Create Razorpay Order
    public String createOrder(int amount) throws Exception {

        if (amount <= 0) {
            throw new IllegalArgumentException(
                    "Amount must be greater than zero"
            );
        }

        RazorpayClient razorpay = new RazorpayClient(
                razorpayConfig.getKeyId(),
                razorpayConfig.getKeySecret()
        );

        JSONObject options = new JSONObject();

        options.put("amount", Math.multiplyExact(amount, 100));
        options.put("currency", "INR");
        options.put("receipt", "receipt_" + System.currentTimeMillis());

        Order order = razorpay.orders.create(options);

        return order.toJson().toString();
    }

    // Verify Razorpay Payment Signature
    public boolean verifyPayment(
            String orderId,
            String paymentId,
            String signature
    ) throws Exception {

        JSONObject options = new JSONObject();

        options.put("razorpay_order_id", orderId);
        options.put("razorpay_payment_id", paymentId);
        options.put("razorpay_signature", signature);

        return Utils.verifyPaymentSignature(
                options,
                razorpayConfig.getKeySecret()
        );
    }
}