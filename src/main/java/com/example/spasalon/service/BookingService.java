package com.example.spasalon.service;

import com.example.spasalon.dto.*;
import com.example.spasalon.model.AppointmentStatus;

import java.time.LocalDate;
import java.util.List;

public interface BookingService {
    List<ScheduleResponse> schedules(String email, String query, String sort);
    default List<ScheduleResponse> schedules(String email, String sort) { return schedules(email, null, sort); }
    default List<ScheduleResponse> schedules(String email) { return schedules(email, null, "masterName"); }
    ScheduleResponse createSchedule(ScheduleRequest request);
    ScheduleResponse updateSchedule(Long id, ScheduleRequest request);
    void deleteSchedule(Long id);
    List<SlotResponse> availableSlots(Long serviceId, Long masterId, LocalDate date);
    AppointmentResponse book(String email, AppointmentRequest request);
    List<AppointmentResponse> appointments(String email, String query, String sort);
    AppointmentResponse updateAppointmentStatus(String email, Long appointmentId, AppointmentStatus status);
    void cancelAppointment(String email, Long appointmentId);
}
