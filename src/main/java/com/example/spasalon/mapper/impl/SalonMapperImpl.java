package com.example.spasalon.mapper.impl;

import com.example.spasalon.dto.*;
import com.example.spasalon.mapper.SalonMapper;
import com.example.spasalon.model.*;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.Locale;

@Component
public class SalonMapperImpl implements SalonMapper {
    @Override
    public UserResponse toResponse(AppUser user) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                user.getRole(), user.getCreatedAt());
    }

    @Override
    public ServiceResponse toResponse(SpaService service) {
        return new ServiceResponse(service.getId(), service.getName(), service.getDescription(),
                service.getDurationMinutes(), service.getPrice(), service.isActive());
    }

    @Override
    public MasterResponse toMasterResponse(AppUser user) {
        return new MasterResponse(user.getId(), user.getFullName());
    }

    @Override
    public ScheduleResponse toResponse(MasterSchedule schedule) {
        String dayName = DayOfWeek.of(schedule.getDayOfWeek())
                .getDisplayName(TextStyle.FULL, Locale.forLanguageTag("ru"));
        return new ScheduleResponse(schedule.getId(), schedule.getMaster().getId(),
                schedule.getMaster().getFullName(), schedule.getDayOfWeek(), dayName,
                schedule.getStartTime(), schedule.getEndTime());
    }

    @Override
    public AppointmentResponse toResponse(Appointment appointment) {
        return new AppointmentResponse(appointment.getId(), appointment.getClient().getFullName(),
                appointment.getMaster().getFullName(), appointment.getSpaService().getName(),
                appointment.getStartAt(), appointment.getEndAt(), appointment.getStatus());
    }

    @Override
    public void update(SpaService service, ServiceRequest request) {
        service.setName(request.name().strip());
        service.setDescription(request.description().strip());
        service.setDurationMinutes(request.durationMinutes());
        service.setPrice(request.price());
        service.setActive(request.active());
    }

    @Override
    public void update(MasterSchedule schedule, ScheduleRequest request, AppUser master) {
        schedule.setMaster(master);
        schedule.setDayOfWeek(request.dayOfWeek());
        schedule.setStartTime(request.startTime());
        schedule.setEndTime(request.endTime());
    }
}
