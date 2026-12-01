package com.michael.commerce.exception;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(LocalDateTime timestamp, int status, String error,
                            String message, Map<String, String> details) {}