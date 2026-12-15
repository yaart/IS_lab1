package com.example.islab1.auth.dto;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.Role;

public record UserDto(Long id, String username, Role role) {
    public static UserDto from(AppUser user) {
        return new UserDto(user.getId(), user.getUsername(), user.getRole());
    }
}
