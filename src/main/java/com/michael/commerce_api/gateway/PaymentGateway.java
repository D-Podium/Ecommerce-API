package com.michael.commerce.gateway;

public interface PaymentGateway {
    /** Charges the customer's card/bank and returns the gateway's reference. */
    String charge(BigDecimal amount);
}