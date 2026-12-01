package com.michael.commerce.enums;

public enum OrderStatus {
    PENDING, PAID, SHIPPED, CANCELLED;

    public boolean canTransitionTo(OrderStatus next) {
        return switch (this) {
            case PENDING -> next == PAID || next == CANCELLED;
            case PAID -> next == SHIPPED || next == CANCELLED;   // (PAID -> CANCELLED needs a refund, added in the wallet stage)
            case SHIPPED, CANCELLED -> false;
        };
    }
}