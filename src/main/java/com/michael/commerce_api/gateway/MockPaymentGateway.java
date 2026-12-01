package com.michael.commerce.gateway;

@Component
public class MockPaymentGateway implements PaymentGateway {

    @Override
    public String charge(BigDecimal amount) {
        // A real implementation would call Stripe, Paystack, etc. here. We just fake a reference.
        return "MOCK-" + UUID.randomUUID();
    }
}