package com.michael.commerce.dto.request;

public record OrderItemRequest(
        @NotNull Long productId,
        @NotNull @Min(1) @Max(1000) Integer quantity
) {}