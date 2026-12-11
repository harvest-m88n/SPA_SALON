package com.example.spasalon.mapper;

import com.example.spasalon.dto.AppointmentResponse;
import com.example.spasalon.dto.MasterResponse;
import com.example.spasalon.dto.ScheduleRequest;
import com.example.spasalon.dto.ScheduleResponse;
import com.example.spasalon.dto.ServiceRequest;
import com.example.spasalon.dto.ServiceResponse;
import com.example.spasalon.dto.UserResponse;
import com.example.spasalon.model.AppUser;
import com.example.spasalon.model.Appointment;
import com.example.spasalon.model.MasterSchedule;
import com.example.spasalon.model.SpaService;

public interface SalonMapper {
    UserResponse toResponse(AppUser user);
    ServiceResponse toResponse(SpaService service);
    MasterResponse toMasterResponse(AppUser user);
    ScheduleResponse toResponse(MasterSchedule schedule);
    AppointmentResponse toResponse(Appointment appointment);
    void update(SpaService service, ServiceRequest request);
    void update(MasterSchedule schedule, ScheduleRequest request, AppUser master);
}
