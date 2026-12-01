package com.michael.commerce.dto.response;

public record ProductResponse(Long productId, String name, String description, BigDecimal price,
                              Integer stockQuantity, LocalDateTime createdAt, LocalDateTime updatedAt) {
    public static ProductResponse from(Product p) {
        return new ProductResponse(p.getProductId(), p.getName(), p.getDescription(), p.getPrice(),
                p.getStockQuantity(), p.getCreatedAt(), p.getUpdatedAt());
    }
}