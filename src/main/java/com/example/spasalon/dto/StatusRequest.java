package com.example.spasalon.dto;

import com.example.spasalon.model.AppointmentStatus;
import jakarta.validation.constraints.NotNull;

public record StatusRequest(@NotNull AppointmentStatus status) {
}
