package com.example.spasalon.dto;

import com.example.spasalon.model.Role;

import java.time.LocalDateTime;

public record UserResponse(Long id, String fullName, String email, String phone, Role role, LocalDateTime createdAt) {
}
