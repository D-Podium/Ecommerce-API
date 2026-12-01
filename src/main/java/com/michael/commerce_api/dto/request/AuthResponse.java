package com.michael.commerce.dto.response;

public record AuthResponse(String token, String tokenType, UserResponse user) {}