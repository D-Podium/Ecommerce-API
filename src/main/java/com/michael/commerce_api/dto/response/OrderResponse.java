package com.michael.commerce.dto.response;

public record OrderResponse(Long orderId, Long userId, OrderStatus status, BigDecimal totalAmount,
                            List<OrderItemResponse> items, LocalDateTime createdAt, LocalDateTime updatedAt) {
    public static OrderResponse from(Order o) {
        return new OrderResponse(o.getOrderId(), o.getUser().getUserId(), o.getStatus(), o.getTotalAmount(),
                o.getItems().stream().map(OrderItemResponse::from).toList(),
                o.getCreatedAt(), o.getUpdatedAt());
    }
}