package com.michael.commerce.dto.response;

public record UserResponse(Long userId, String fullName, String email, Role role, LocalDateTime createdAt) {
    public static UserResponse from(User user) {
        return new UserResponse(user.getUserId(), user.getFullName(), user.getEmail(),
                user.getRole(), user.getCreatedAt());
    }
}