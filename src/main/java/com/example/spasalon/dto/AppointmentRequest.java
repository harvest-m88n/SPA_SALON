package com.example.spasalon.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;

public record AppointmentRequest(
        @NotNull Long serviceId,
        @NotNull Long masterId,
        @NotNull LocalDate date,
        @NotNull LocalTime time) {
}
