package com.example.spasalon.dto;

import java.time.LocalTime;

public record ScheduleResponse(Long id, Long masterId, String masterName, Integer dayOfWeek, String dayName, LocalTime startTime, LocalTime endTime) {
}
