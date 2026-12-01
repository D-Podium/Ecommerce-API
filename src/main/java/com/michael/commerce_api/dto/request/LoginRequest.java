package com.michael.commerce.dto.request;

public record LoginRequest(
        @NotBlank @Email String email,
        @NotBlank String password
) {}