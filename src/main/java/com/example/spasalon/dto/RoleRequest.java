package com.example.spasalon.dto;

import com.example.spasalon.model.Role;
import jakarta.validation.constraints.NotNull;

public record RoleRequest(@NotNull Role role) {
}
