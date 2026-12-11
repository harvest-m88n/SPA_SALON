package com.example.spasalon.dto;

public record StatisticsResponse(long totalUsers, long totalAppointments, long bookedAppointments,
                                  long completedAppointments, long cancelledAppointments, long averageWaitingMinutes) {
}
