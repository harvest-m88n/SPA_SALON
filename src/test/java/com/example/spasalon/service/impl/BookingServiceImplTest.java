package com.example.spasalon.service.impl;

import com.example.spasalon.dto.AppointmentResponse;
import com.example.spasalon.dto.ScheduleRequest;
import com.example.spasalon.dto.ScheduleResponse;
import com.example.spasalon.dto.SlotResponse;
import com.example.spasalon.exception.BusinessException;
import com.example.spasalon.mapper.SalonMapper;
import com.example.spasalon.model.*;
import com.example.spasalon.repository.AppointmentRepository;
import com.example.spasalon.repository.MasterScheduleRepository;
import com.example.spasalon.repository.SpaServiceRepository;
import com.example.spasalon.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BookingServiceImplTest {
    @Mock private UserRepository users;
    @Mock private SpaServiceRepository services;
    @Mock private MasterScheduleRepository schedules;
    @Mock private AppointmentRepository appointments;
    @Mock private SalonMapper mapper;

    @InjectMocks private BookingServiceImpl service;

    private AppUser client;
    private AppUser master;
    private SpaService spaService;
    private LocalDate monday;

    @BeforeEach
    void setUp() {
        client = user(1L, "client@example.ru", Role.CLIENT);
        master = user(2L, "master@example.ru", Role.MASTER);
        spaService = service(3L, 60);
        monday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
    }

    @Test
    void availableSlotsReturnsOnlyFreeIntervals() {
        when(services.findById(3L)).thenReturn(Optional.of(spaService));
        when(users.findById(2L)).thenReturn(Optional.of(master));
        when(schedules.findByMaster_IdAndDayOfWeek(2L, 1)).thenReturn(Optional.of(schedule(master, 9, 12)));
        when(appointments.findByMaster_IdAndStartAtGreaterThanEqualAndStartAtLessThan(
                eq(2L), any(), any())).thenReturn(List.of(appointment(client, master, spaService,
                monday.atTime(10, 0), monday.atTime(11, 0), AppointmentStatus.BOOKED)));

        List<SlotResponse> slots = service.availableSlots(3L, 2L, monday);

        assertEquals(List.of(LocalTime.of(9, 0), LocalTime.of(11, 0)), slots.stream().map(SlotResponse::time).toList());
    }

    @Test
    void availableSlotsReturnsEmptyWhenMasterDoesNotWorkThatDay() {
        when(services.findById(3L)).thenReturn(Optional.of(spaService));
        when(users.findById(2L)).thenReturn(Optional.of(master));
        when(schedules.findByMaster_IdAndDayOfWeek(2L, 1)).thenReturn(Optional.empty());

        assertTrue(service.availableSlots(3L, 2L, monday).isEmpty());
    }

    @Test
    void availableSlotsRejectsInactiveService() {
        spaService.setActive(false);
        when(services.findById(3L)).thenReturn(Optional.of(spaService));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.availableSlots(3L, 2L, monday)).getStatus());
    }

    @Test
    void availableSlotsRejectsPastDate() {
        when(services.findById(3L)).thenReturn(Optional.of(spaService));
        when(users.findById(2L)).thenReturn(Optional.of(master));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.availableSlots(3L, 2L, LocalDate.now().minusDays(1))).getStatus());
    }

    @Test
    void createScheduleSavesValidSchedule() {
        ScheduleRequest request = new ScheduleRequest(2L, 1, LocalTime.of(9, 0), LocalTime.of(18, 0));
        MasterSchedule schedule = new MasterSchedule();
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(schedules.findByMaster_IdAndDayOfWeek(2L, 1)).thenReturn(Optional.empty());
        when(schedules.save(any(MasterSchedule.class))).thenReturn(schedule);
        when(mapper.toResponse(schedule)).thenReturn(new ScheduleResponse(1L, 2L, "Мастер", 1,
                "понедельник", LocalTime.of(9, 0), LocalTime.of(18, 0)));

        assertNotNull(service.createSchedule(request));
        verify(schedules).save(any(MasterSchedule.class));
    }

    @Test
    void createScheduleRejectsDuplicateDay() {
        ScheduleRequest request = new ScheduleRequest(2L, 1, LocalTime.of(9, 0), LocalTime.of(18, 0));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(schedules.findByMaster_IdAndDayOfWeek(2L, 1)).thenReturn(Optional.of(new MasterSchedule()));

        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.createSchedule(request)).getStatus());
    }

    @Test
    void createScheduleRejectsIncorrectTime() {
        ScheduleRequest request = new ScheduleRequest(2L, 1, LocalTime.of(10, 0), LocalTime.of(9, 0));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.createSchedule(request)).getStatus());
    }

    @Test
    void updateScheduleRejectsTimeThatConflictsWithFutureBooking() {
        MasterSchedule schedule = schedule(master, 9, 18);
        schedule.setId(5L);
        ScheduleRequest request = new ScheduleRequest(2L, 1, LocalTime.of(10, 0), LocalTime.of(18, 0));
        Appointment future = appointment(client, master, spaService,
                monday.atTime(9, 0), monday.atTime(10, 0), AppointmentStatus.BOOKED);
        when(schedules.findById(5L)).thenReturn(Optional.of(schedule));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(users.findById(2L)).thenReturn(Optional.of(master));
        when(schedules.existsByMaster_IdAndDayOfWeekAndIdNot(2L, 1, 5L)).thenReturn(false);
        when(appointments.findByMaster_IdAndStatusAndEndAtGreaterThanEqual(eq(2L),
                eq(AppointmentStatus.BOOKED), any())).thenReturn(List.of(future));

        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateSchedule(5L, request)).getStatus());
    }

    @Test
    void deleteScheduleRejectsWhenFutureBookingExists() {
        MasterSchedule schedule = schedule(master, 9, 18);
        schedule.setId(5L);
        Appointment future = appointment(client, master, spaService,
                monday.atTime(9, 0), monday.atTime(10, 0), AppointmentStatus.BOOKED);
        when(schedules.findById(5L)).thenReturn(Optional.of(schedule));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(appointments.findByMaster_IdAndStatusAndEndAtGreaterThanEqual(eq(2L),
                eq(AppointmentStatus.BOOKED), any())).thenReturn(List.of(future));

        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.deleteSchedule(5L)).getStatus());
        verify(schedules, never()).delete(any());
    }

    @Test
    void bookLocksMasterAndSavesAppointment() {
        when(users.findByEmailIgnoreCase("client@example.ru")).thenReturn(Optional.of(client));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(services.findById(3L)).thenReturn(Optional.of(spaService));
        when(schedules.findByMaster_IdAndDayOfWeek(2L, 1)).thenReturn(Optional.of(schedule(master, 9, 18)));
        when(appointments.findByMaster_IdAndStartAtGreaterThanEqualAndStartAtLessThan(eq(2L), any(), any()))
                .thenReturn(List.of());
        when(appointments.save(any(Appointment.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(mapper.toResponse(any(Appointment.class))).thenReturn(new AppointmentResponse(1L, "Клиент", "Мастер",
                "Массаж", monday.atTime(9, 0), monday.atTime(10, 0), AppointmentStatus.BOOKED));

        AppointmentResponse response = service.book("client@example.ru",
                new com.example.spasalon.dto.AppointmentRequest(3L, 2L, monday, LocalTime.of(9, 0)));

        assertEquals(AppointmentStatus.BOOKED, response.status());
        verify(users).findByIdForUpdate(2L);
        verify(appointments).save(any(Appointment.class));
    }

    @Test
    void bookRejectsOccupiedTime() {
        when(users.findByEmailIgnoreCase("client@example.ru")).thenReturn(Optional.of(client));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(services.findById(3L)).thenReturn(Optional.of(spaService));
        when(schedules.findByMaster_IdAndDayOfWeek(2L, 1)).thenReturn(Optional.of(schedule(master, 9, 18)));
        when(appointments.findByMaster_IdAndStartAtGreaterThanEqualAndStartAtLessThan(eq(2L), any(), any()))
                .thenReturn(List.of(appointment(client, master, spaService,
                        monday.atTime(9, 0), monday.atTime(10, 0), AppointmentStatus.BOOKED)));

        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.book("client@example.ru", new com.example.spasalon.dto.AppointmentRequest(
                        3L, 2L, monday, LocalTime.of(9, 0)))).getStatus());
        verify(appointments, never()).save(any());
    }

    @Test
    void masterCannotCompleteFutureAppointment() {
        Appointment appointment = appointment(client, master, spaService,
                monday.atTime(9, 0), monday.atTime(10, 0), AppointmentStatus.BOOKED);
        when(users.findByEmailIgnoreCase("master@example.ru")).thenReturn(Optional.of(master));
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment));

        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateAppointmentStatus("master@example.ru", 7L, AppointmentStatus.COMPLETED)).getStatus());
    }

    @Test
    void masterCannotChangeAnotherMastersAppointment() {
        AppUser otherMaster = user(9L, "other@example.ru", Role.MASTER);
        Appointment appointment = appointment(client, otherMaster, spaService,
                monday.atTime(9, 0), monday.atTime(10, 0), AppointmentStatus.BOOKED);
        appointment.setEndAt(LocalDateTime.now().minusMinutes(1));
        when(users.findByEmailIgnoreCase("master@example.ru")).thenReturn(Optional.of(master));
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment));

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> service.updateAppointmentStatus("master@example.ru", 7L, AppointmentStatus.COMPLETED)).getStatus());
    }

    @Test
    void clientCanCancelOwnFutureBooking() {
        Appointment appointment = appointment(client, master, spaService,
                LocalDateTime.now().plusDays(2), LocalDateTime.now().plusDays(2).plusHours(1), AppointmentStatus.BOOKED);
        when(users.findByEmailIgnoreCase("client@example.ru")).thenReturn(Optional.of(client));
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment));

        service.cancelAppointment("client@example.ru", 7L);

        assertEquals(AppointmentStatus.CANCELLED, appointment.getStatus());
    }

    @Test
    void clientCannotCancelAnotherClientsBooking() {
        AppUser anotherClient = user(8L, "other-client@example.ru", Role.CLIENT);
        Appointment appointment = appointment(anotherClient, master, spaService,
                LocalDateTime.now().plusDays(2), LocalDateTime.now().plusDays(2).plusHours(1), AppointmentStatus.BOOKED);
        when(users.findByEmailIgnoreCase("client@example.ru")).thenReturn(Optional.of(client));
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment));

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> service.cancelAppointment("client@example.ru", 7L)).getStatus());
    }


    @Test
    void masterSeesOnlyOwnSchedule() {
        MasterSchedule schedule = schedule(master, 9, 18);
        when(users.findByEmailIgnoreCase("master@example.ru")).thenReturn(Optional.of(master));
        when(schedules.findByMaster_IdOrderByDayOfWeek(2L)).thenReturn(List.of(schedule));
        when(mapper.toResponse(schedule)).thenReturn(new ScheduleResponse(1L, 2L, "Мастер", 1,
                "понедельник", LocalTime.of(9, 0), LocalTime.of(18, 0)));

        assertEquals(1, service.schedules("master@example.ru").size());
        verify(schedules).findByMaster_IdOrderByDayOfWeek(2L);
    }

    @Test
    void adminSeesAllSchedules() {
        AppUser admin = user(3L, "admin@example.ru", Role.ADMIN);
        MasterSchedule schedule = schedule(master, 9, 18);
        when(users.findByEmailIgnoreCase("admin@example.ru")).thenReturn(Optional.of(admin));
        when(schedules.findAll()).thenReturn(List.of(schedule));
        when(mapper.toResponse(schedule)).thenReturn(new ScheduleResponse(1L, 2L, "Мастер", 1,
                "понедельник", LocalTime.of(9, 0), LocalTime.of(18, 0)));

        assertEquals(1, service.schedules("admin@example.ru").size());
    }

    @Test
    void adminCanSearchSchedulesByNameSurnameAndPatronymic() {
        AppUser admin = user(3L, "admin@example.ru", Role.ADMIN);
        AppUser searchedMaster = user(4L, "petr@example.ru", Role.MASTER);
        searchedMaster.setFullName("Пётр Иванович Сидоров");
        AppUser otherMaster = user(5L, "anna@example.ru", Role.MASTER);
        otherMaster.setFullName("Анна Сергеевна Соколова");
        MasterSchedule searchedSchedule = schedule(searchedMaster, 9, 18);
        MasterSchedule otherSchedule = schedule(otherMaster, 10, 17);

        when(users.findByEmailIgnoreCase("admin@example.ru")).thenReturn(Optional.of(admin));
        when(schedules.findAll()).thenReturn(List.of(searchedSchedule, otherSchedule));
        when(mapper.toResponse(searchedSchedule)).thenReturn(new ScheduleResponse(1L, 4L,
                "Пётр Иванович Сидоров", 1, "понедельник", LocalTime.of(9, 0), LocalTime.of(18, 0)));

        List<ScheduleResponse> bySurname = service.schedules("admin@example.ru", "СИДОРОВ", "masterName");
        List<ScheduleResponse> byNameAndPatronymic =
                service.schedules("admin@example.ru", "ИВАНОВИЧ ПЕТР", "masterName");

        assertEquals(List.of("Пётр Иванович Сидоров"),
                bySurname.stream().map(ScheduleResponse::masterName).toList());
        assertEquals(List.of("Пётр Иванович Сидоров"),
                byNameAndPatronymic.stream().map(ScheduleResponse::masterName).toList());
        assertTrue(service.schedules("admin@example.ru", "несуществующий", "masterName").isEmpty());
    }

    @Test
    void adminCanSortSchedulesByMasterNameDescending() {
        AppUser admin = user(3L, "admin@example.ru", Role.ADMIN);
        AppUser anna = user(4L, "anna@example.ru", Role.MASTER);
        anna.setFullName("Анна Соколова");
        AppUser yana = user(5L, "yana@example.ru", Role.MASTER);
        yana.setFullName("Яна Иванова");
        MasterSchedule annaSchedule = schedule(anna, 9, 18);
        MasterSchedule yanaSchedule = schedule(yana, 10, 17);
        when(users.findByEmailIgnoreCase("admin@example.ru")).thenReturn(Optional.of(admin));
        when(schedules.findAll()).thenReturn(List.of(annaSchedule, yanaSchedule));
        when(mapper.toResponse(annaSchedule)).thenReturn(new ScheduleResponse(1L, 4L, "Анна Соколова", 1,
                "понедельник", LocalTime.of(9, 0), LocalTime.of(18, 0)));
        when(mapper.toResponse(yanaSchedule)).thenReturn(new ScheduleResponse(2L, 5L, "Яна Иванова", 1,
                "понедельник", LocalTime.of(10, 0), LocalTime.of(17, 0)));

        List<ScheduleResponse> result = service.schedules("admin@example.ru", "masterNameDesc");

        assertEquals(List.of("Яна Иванова", "Анна Соколова"),
                result.stream().map(ScheduleResponse::masterName).toList());
    }

    @Test
    void adminCanSortSchedulesByDayAscending() {
        AppUser admin = user(3L, "admin@example.ru", Role.ADMIN);
        MasterSchedule friday = schedule(master, 9, 18);
        friday.setDayOfWeek(DayOfWeek.FRIDAY.getValue());
        MasterSchedule monday = schedule(master, 10, 17);
        monday.setDayOfWeek(DayOfWeek.MONDAY.getValue());
        when(users.findByEmailIgnoreCase("admin@example.ru")).thenReturn(Optional.of(admin));
        when(schedules.findAll()).thenReturn(List.of(friday, monday));
        when(mapper.toResponse(monday)).thenReturn(new ScheduleResponse(1L, 2L, "Мастер", 1,
                "понедельник", LocalTime.of(10, 0), LocalTime.of(17, 0)));
        when(mapper.toResponse(friday)).thenReturn(new ScheduleResponse(2L, 2L, "Мастер", 5,
                "пятница", LocalTime.of(9, 0), LocalTime.of(18, 0)));

        List<ScheduleResponse> result = service.schedules("admin@example.ru", "day");

        assertEquals(List.of(1, 5), result.stream().map(ScheduleResponse::dayOfWeek).toList());
    }

    @Test
    void updateScheduleChangesWorkingHoursWhenNoBookingsConflict() {
        MasterSchedule schedule = schedule(master, 9, 18);
        schedule.setId(5L);
        ScheduleRequest request = new ScheduleRequest(2L, 1, LocalTime.of(10, 0), LocalTime.of(18, 0));
        when(schedules.findById(5L)).thenReturn(Optional.of(schedule));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(users.findById(2L)).thenReturn(Optional.of(master));
        when(schedules.existsByMaster_IdAndDayOfWeekAndIdNot(2L, 1, 5L)).thenReturn(false);
        when(appointments.findByMaster_IdAndStatusAndEndAtGreaterThanEqual(eq(2L),
                eq(AppointmentStatus.BOOKED), any())).thenReturn(List.of());
        when(mapper.toResponse(schedule)).thenReturn(new ScheduleResponse(5L, 2L, "Мастер", 1,
                "понедельник", LocalTime.of(10, 0), LocalTime.of(18, 0)));

        assertEquals(LocalTime.of(10, 0), service.updateSchedule(5L, request).startTime());
        verify(mapper).update(schedule, request, master);
    }

    @Test
    void deleteScheduleRemovesScheduleWhenNoFutureBookingsExist() {
        MasterSchedule schedule = schedule(master, 9, 18);
        schedule.setId(5L);
        when(schedules.findById(5L)).thenReturn(Optional.of(schedule));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(appointments.findByMaster_IdAndStatusAndEndAtGreaterThanEqual(eq(2L),
                eq(AppointmentStatus.BOOKED), any())).thenReturn(List.of());

        service.deleteSchedule(5L);

        verify(schedules).delete(schedule);
    }

    @Test
    void appointmentsReturnsOnlyRowsMatchingSearch() {
        Appointment matching = appointment(client, master, spaService,
                monday.atTime(9, 0), monday.atTime(10, 0), AppointmentStatus.BOOKED);
        Appointment other = appointment(client, master, service(4L, 30),
                monday.atTime(11, 0), monday.atTime(11, 30), AppointmentStatus.BOOKED);
        other.getSpaService().setName("Ароматерапия");
        when(users.findByEmailIgnoreCase("client@example.ru")).thenReturn(Optional.of(client));
        when(appointments.findByClient_IdOrderByStartAtDesc(1L)).thenReturn(List.of(matching, other));
        when(mapper.toResponse(matching)).thenReturn(new AppointmentResponse(1L, "Иван", "Анна", "Массаж",
                matching.getStartAt(), matching.getEndAt(), matching.getStatus()));

        List<AppointmentResponse> result = service.appointments("client@example.ru", "масс", "dateDesc");

        assertEquals(1, result.size());
        assertEquals("Массаж", result.get(0).serviceName());
    }

    @Test
    void masterCanCompleteOwnAppointmentAfterEnd() {
        Appointment appointment = appointment(client, master, spaService,
                LocalDateTime.now().minusHours(2), LocalDateTime.now().minusHours(1), AppointmentStatus.BOOKED);
        when(users.findByEmailIgnoreCase("master@example.ru")).thenReturn(Optional.of(master));
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment));
        when(mapper.toResponse(appointment)).thenReturn(new AppointmentResponse(7L, "Клиент", "Мастер", "Массаж",
                appointment.getStartAt(), appointment.getEndAt(), AppointmentStatus.COMPLETED));

        assertEquals(AppointmentStatus.COMPLETED,
                service.updateAppointmentStatus("master@example.ru", 7L, AppointmentStatus.COMPLETED).status());
        assertEquals(AppointmentStatus.COMPLETED, appointment.getStatus());
    }

    @Test
    void adminCanCancelFutureAppointment() {
        AppUser admin = user(3L, "admin@example.ru", Role.ADMIN);
        Appointment appointment = appointment(client, master, spaService,
                LocalDateTime.now().plusDays(2), LocalDateTime.now().plusDays(2).plusHours(1), AppointmentStatus.BOOKED);
        when(users.findByEmailIgnoreCase("admin@example.ru")).thenReturn(Optional.of(admin));
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment));
        when(mapper.toResponse(appointment)).thenReturn(new AppointmentResponse(7L, "Клиент", "Мастер", "Массаж",
                appointment.getStartAt(), appointment.getEndAt(), AppointmentStatus.CANCELLED));

        assertEquals(AppointmentStatus.CANCELLED,
                service.updateAppointmentStatus("admin@example.ru", 7L, AppointmentStatus.CANCELLED).status());
    }

    @Test
    void availableSlotsRejectsUnsupportedServiceDuration() {
        spaService.setDurationMinutes(45);
        when(services.findById(3L)).thenReturn(Optional.of(spaService));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.availableSlots(3L, 2L, monday)).getStatus());
    }

    private AppUser user(Long id, String email, Role role) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setEmail(email);
        user.setFullName(email);
        user.setRole(role);
        return user;
    }

    private SpaService service(Long id, int duration) {
        SpaService item = new SpaService();
        item.setId(id);
        item.setName("Массаж");
        item.setDurationMinutes(duration);
        item.setPrice(new BigDecimal("2500.00"));
        item.setActive(true);
        return item;
    }

    private MasterSchedule schedule(AppUser master, int start, int end) {
        MasterSchedule schedule = new MasterSchedule();
        schedule.setMaster(master);
        schedule.setDayOfWeek(DayOfWeek.MONDAY.getValue());
        schedule.setStartTime(LocalTime.of(start, 0));
        schedule.setEndTime(LocalTime.of(end, 0));
        return schedule;
    }

    private Appointment appointment(AppUser client, AppUser master, SpaService service,
                                    LocalDateTime start, LocalDateTime end, AppointmentStatus status) {
        Appointment appointment = new Appointment();
        appointment.setId(7L);
        appointment.setClient(client);
        appointment.setMaster(master);
        appointment.setSpaService(service);
        appointment.setStartAt(start);
        appointment.setEndAt(end);
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setStatus(status);
        return appointment;
    }
}
