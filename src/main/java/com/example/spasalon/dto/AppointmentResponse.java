package com.example.spasalon.dto;

import com.example.spasalon.model.AppointmentStatus;

import java.time.LocalDateTime;

public record AppointmentResponse(Long id, String clientName, String masterName, String serviceName,
                                  LocalDateTime startAt, LocalDateTime endAt, AppointmentStatus status) {
}
