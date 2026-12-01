package com.michael.commerce.dto.response;

public record OrderItemResponse(Long productId, String productName, Integer quantity,
                                BigDecimal unitPrice, BigDecimal lineTotal) {
    public static OrderItemResponse from(OrderItem i) {
        return new OrderItemResponse(i.getProduct().getProductId(), i.getProduct().getName(),
                i.getQuantity(), i.getUnitPrice(),
                i.getUnitPrice().multiply(BigDecimal.valueOf(i.getQuantity())));
    }
}