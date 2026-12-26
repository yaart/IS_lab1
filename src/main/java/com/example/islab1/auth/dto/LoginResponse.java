package com.example.islab1.auth.dto;

public record LoginResponse(String token, long expiresIn, UserDto user) {
}
