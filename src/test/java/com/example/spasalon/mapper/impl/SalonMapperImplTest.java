package com.example.spasalon.mapper.impl;

import com.example.spasalon.dto.ScheduleRequest;
import com.example.spasalon.dto.ServiceRequest;
import com.example.spasalon.model.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class SalonMapperImplTest {
    private final SalonMapperImpl mapper = new SalonMapperImpl();

    @Test
    void mapsUserWithoutPassword() {
        AppUser user = new AppUser();
        user.setId(1L);
        user.setFullName("Иван Петров");
        user.setEmail("ivan@example.ru");
        user.setPhone("123");
        user.setPasswordHash("secret");
        user.setRole(Role.CLIENT);
        user.setCreatedAt(LocalDateTime.now());

        assertEquals("ivan@example.ru", mapper.toResponse(user).email());
        assertEquals(Role.CLIENT, mapper.toResponse(user).role());
    }

    @Test
    void mapsService() {
        SpaService service = new SpaService();
        service.setId(2L);
        service.setName("Массаж");
        service.setDescription("Описание");
        service.setDurationMinutes(60);
        service.setPrice(new BigDecimal("2500"));
        service.setActive(true);

        assertEquals("Массаж", mapper.toResponse(service).name());
        assertEquals(60, mapper.toResponse(service).durationMinutes());
    }

    @Test
    void mapsScheduleAndRussianDayName() {
        AppUser master = new AppUser();
        master.setId(3L);
        master.setFullName("Анна");
        MasterSchedule schedule = new MasterSchedule();
        schedule.setId(4L);
        schedule.setMaster(master);
        schedule.setDayOfWeek(1);
        schedule.setStartTime(LocalTime.of(9, 0));
        schedule.setEndTime(LocalTime.of(18, 0));

        assertTrue(mapper.toResponse(schedule).dayName().toLowerCase().contains("понедельник"));
    }


    @Test
    void mapsMaster() {
        AppUser master = new AppUser();
        master.setId(5L);
        master.setFullName("Анна Соколова");
        assertEquals("Анна Соколова", mapper.toMasterResponse(master).fullName());
    }

    @Test
    void mapsAppointment() {
        AppUser client = new AppUser();
        client.setFullName("Иван");
        AppUser master = new AppUser();
        master.setFullName("Анна");
        SpaService service = new SpaService();
        service.setName("Массаж");
        Appointment appointment = new Appointment();
        appointment.setId(8L);
        appointment.setClient(client);
        appointment.setMaster(master);
        appointment.setSpaService(service);
        appointment.setStartAt(LocalDateTime.now());
        appointment.setEndAt(LocalDateTime.now().plusHours(1));
        appointment.setStatus(AppointmentStatus.BOOKED);

        assertEquals("Иван", mapper.toResponse(appointment).clientName());
        assertEquals("Массаж", mapper.toResponse(appointment).serviceName());
    }

    @Test
    void updatesServiceFromRequest() {
        SpaService service = new SpaService();
        ServiceRequest request = new ServiceRequest(" Массаж ", " Описание ", 90,
                new BigDecimal("3000"), false);
        mapper.update(service, request);

        assertEquals("Массаж", service.getName());
        assertEquals("Описание", service.getDescription());
        assertEquals(90, service.getDurationMinutes());
        assertFalse(service.isActive());
    }

    @Test
    void updatesScheduleFromRequest() {
        AppUser master = new AppUser();
        master.setId(3L);
        ScheduleRequest request = new ScheduleRequest(3L, 2, LocalTime.of(10, 0), LocalTime.of(17, 0));
        MasterSchedule schedule = new MasterSchedule();
        mapper.update(schedule, request, master);

        assertEquals(master, schedule.getMaster());
        assertEquals(2, schedule.getDayOfWeek());
        assertEquals(LocalTime.of(17, 0), schedule.getEndTime());
    }
}
