package com.example.spasalon;

import com.example.spasalon.model.*;
import com.example.spasalon.config.DataInitializer;
import com.example.spasalon.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApplicationIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private SpaServiceRepository services;

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private MasterScheduleRepository schedules;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DataInitializer dataInitializer;

    @Autowired
    private SessionRegistry sessionRegistry;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void clearAppointments() {
        appointments.deleteAll();
        users.findByEmailIgnoreCase("session-test-master@example.ru").ifPresent(users::delete);
    }


    @Test
    void databaseRejectsServiceWithUnsupportedDuration() {
        SpaService service = new SpaService();
        service.setName("Услуга с некорректной длительностью");
        service.setDescription("Проверка ограничения базы данных");
        service.setDurationMinutes(45);
        service.setPrice(new BigDecimal("1000.00"));
        service.setActive(true);

        org.junit.jupiter.api.Assertions.assertThrows(DataIntegrityViolationException.class,
                () -> services.saveAndFlush(service));
    }

    @Test
    void apiRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/services"))
                .andExpect(status().isUnauthorized());
    }


    @Test
    void changingRoleExpiresPreviouslyAuthenticatedUserSession() throws Exception {
        AppUser master = new AppUser();
        master.setEmail("session-test-master@example.ru");
        master.setFullName("Мастер для проверки сессии");
        master.setPasswordHash(passwordEncoder.encode("master123"));
        master.setPhone("");
        master.setRole(Role.MASTER);
        master.setCreatedAt(LocalDateTime.now());
        master = users.save(master);
        Long masterId = master.getId();
        String masterEmail = master.getEmail();

        MvcResult loginResult = mockMvc.perform(post("/login")
                        .param("email", masterEmail)
                        .param("password", "master123")
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isNoContent())
                .andReturn();
        MockHttpSession masterSession = (MockHttpSession) loginResult.getRequest().getSession(false);
        org.junit.jupiter.api.Assertions.assertNotNull(masterSession);

        MvcResult secondLoginResult = mockMvc.perform(post("/login")
                        .param("email", masterEmail)
                        .param("password", "master123")
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isNoContent())
                .andReturn();
        MockHttpSession secondMasterSession = (MockHttpSession) secondLoginResult.getRequest().getSession(false);
        org.junit.jupiter.api.Assertions.assertNotNull(secondMasterSession);
        org.junit.jupiter.api.Assertions.assertTrue(sessionRegistry.getAllPrincipals().stream()
                .anyMatch(principal -> principal instanceof UserDetails details
                        && details.getUsername().equals(masterEmail)));

        mockMvc.perform(patch("/api/users/" + masterId + "/role")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"CLIENT\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/appointments").session(masterSession))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/app.html").session(secondMasterSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login.html"));
        users.deleteById(masterId);
    }

    @Test
    void clientCanSeeServicesButCannotManageUsers() throws Exception {
        mockMvc.perform(get("/api/services")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").exists());

        mockMvc.perform(get("/api/users")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateUserAndPasswordIsEncoded() throws Exception {
        String email = "admin-created-" + System.nanoTime() + "@example.ru";
        MvcResult result = mockMvc.perform(post("/api/users")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Новый мастер","email":"%s","password":"password123","phone":"+79990000000","role":"MASTER"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("MASTER"))
                .andReturn();
        AppUser created = users.findByEmailIgnoreCase(email).orElseThrow();
        org.junit.jupiter.api.Assertions.assertTrue(passwordEncoder.matches("password123", created.getPasswordHash()));
        org.junit.jupiter.api.Assertions.assertFalse(result.getResponse().getContentAsString().contains("password123"));
        users.delete(created);
    }

    @Test
    void adminCanSortUsersByNameDescending() throws Exception {
        AppUser user = new AppUser();
        user.setEmail("sort-user-" + System.nanoTime() + "@example.ru");
        user.setFullName("Яков Тестовый");
        user.setPasswordHash(passwordEncoder.encode("password123"));
        user.setPhone("");
        user.setRole(Role.CLIENT);
        user.setCreatedAt(LocalDateTime.now());
        user = users.save(user);
        try {
            mockMvc.perform(get("/api/users").param("sort", "nameDesc")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].fullName").value("Яков Тестовый"));
        } finally {
            users.deleteById(user.getId());
        }
    }

    @Test
    void clientCannotCreateUsers() throws Exception {
        mockMvc.perform(post("/api/users")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Новый клиент","email":"blocked@example.ru","password":"password123","phone":"","role":"CLIENT"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanSortSchedulesByDayDescending() throws Exception {
        AppUser master = new AppUser();
        master.setEmail("schedule-sort-" + System.nanoTime() + "@example.ru");
        master.setFullName("Мастер для сортировки");
        master.setPasswordHash(passwordEncoder.encode("password123"));
        master.setPhone("");
        master.setRole(Role.MASTER);
        master.setCreatedAt(LocalDateTime.now());
        master = users.save(master);
        MasterSchedule sunday = new MasterSchedule();
        sunday.setMaster(master);
        sunday.setDayOfWeek(7);
        sunday.setStartTime(LocalTime.of(10, 0));
        sunday.setEndTime(LocalTime.of(16, 0));
        sunday = schedules.save(sunday);
        Long masterId = master.getId();
        Long scheduleId = sunday.getId();
        try {
            mockMvc.perform(get("/api/schedules").param("sort", "dayDesc")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].dayOfWeek").value(7));
        } finally {
            schedules.deleteById(scheduleId);
            users.deleteById(masterId);
        }
    }

    @Test
    void adminCanSearchSchedulesByMasterFullName() throws Exception {
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        String originalName = master.getFullName();
        master.setFullName("Анна Сергеевна Соколова");
        users.save(master);

        try {
            mockMvc.perform(get("/api/schedules").param("q", "СЕРГЕЕВНА")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].masterName").value("Анна Сергеевна Соколова"));
        } finally {
            master.setFullName(originalName);
            users.save(master);
        }
    }

    @Test
    void adminCanCreateService() throws Exception {
        mockMvc.perform(post("/api/services")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Скрабирование","description":"Уходовая процедура","durationMinutes":30,"price":1800,"active":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Скрабирование"));
    }

    @Test
    void clientCanRegister() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Тестовый Клиент","email":"new-client@example.ru","password":"password123","phone":"+79990000000"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CLIENT"));
    }

    @Test
    void clientCanBookAvailableTimeAndMasterCanCompleteAppointment() throws Exception {
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        LocalDate date = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        String request = "{\"serviceId\":" + service.getId() + ",\"masterId\":" + master.getId()
                + ",\"date\":\"" + date + "\",\"time\":\"09:00\"}";

        mockMvc.perform(post("/api/appointments")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BOOKED"));

        Appointment appointment = appointments.findAll().get(0);
        appointment.setStartAt(LocalDateTime.now().minusHours(2));
        appointment.setEndAt(LocalDateTime.now().minusHours(1));
        appointments.save(appointment);
        mockMvc.perform(patch("/api/appointments/" + appointment.getId() + "/status")
                        .with(SecurityMockMvcRequestPostProcessors.user("master@example.ru").roles("MASTER"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void secondAppointmentAtSameTimeIsRejected() throws Exception {
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        AppUser client = users.findByEmailIgnoreCase("client@example.ru").orElseThrow();
        LocalDate date = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        LocalDateTime start = date.atTime(LocalTime.of(9, 0));
        Appointment existing = new Appointment();
        existing.setClient(client);
        existing.setMaster(master);
        existing.setSpaService(service);
        existing.setStartAt(start);
        existing.setEndAt(start.plusMinutes(service.getDurationMinutes()));
        existing.setCreatedAt(LocalDateTime.now());
        existing.setStatus(AppointmentStatus.BOOKED);
        appointments.save(existing);

        mockMvc.perform(post("/api/appointments")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceId\":" + service.getId() + ",\"masterId\":" + master.getId()
                                + ",\"date\":\"" + date + "\",\"time\":\"09:00\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCanViewStatistics() throws Exception {
        mockMvc.perform(get("/api/statistics")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").isNumber());
    }
    @Test
    void masterCannotCompleteAppointmentBeforeItsEnd() throws Exception {
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        AppUser client = users.findByEmailIgnoreCase("client@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        LocalDate date = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        LocalDateTime start = date.atTime(9, 0);
        Appointment appointment = new Appointment();
        appointment.setClient(client);
        appointment.setMaster(master);
        appointment.setSpaService(service);
        appointment.setStartAt(start);
        appointment.setEndAt(start.plusMinutes(service.getDurationMinutes()));
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setStatus(AppointmentStatus.BOOKED);
        appointments.save(appointment);

        mockMvc.perform(patch("/api/appointments/" + appointment.getId() + "/status")
                        .with(SecurityMockMvcRequestPostProcessors.user("master@example.ru").roles("MASTER"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCannotChangeMasterRoleWhileFutureBookingsExist() throws Exception {
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        AppUser client = users.findByEmailIgnoreCase("client@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        LocalDate date = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        Appointment appointment = new Appointment();
        appointment.setClient(client);
        appointment.setMaster(master);
        appointment.setSpaService(service);
        appointment.setStartAt(date.atTime(9, 0));
        appointment.setEndAt(date.atTime(9, 0).plusMinutes(service.getDurationMinutes()));
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setStatus(AppointmentStatus.BOOKED);
        appointments.save(appointment);

        mockMvc.perform(patch("/api/users/" + master.getId() + "/role")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"CLIENT\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCanDeleteMasterWithRelatedData() throws Exception {
        AppUser master = new AppUser();
        master.setEmail("delete-master@example.ru");
        master.setFullName("Мастер для удаления");
        master.setPasswordHash("test-hash");
        master.setRole(Role.MASTER);
        master.setCreatedAt(LocalDateTime.now());
        master = users.save(master);
        Long masterId = master.getId();

        MasterSchedule schedule = new MasterSchedule();
        schedule.setMaster(master);
        schedule.setDayOfWeek(DayOfWeek.MONDAY.getValue());
        schedule.setStartTime(LocalTime.of(9, 0));
        schedule.setEndTime(LocalTime.of(18, 0));
        schedules.save(schedule);

        AppUser client = users.findByEmailIgnoreCase("client@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        Appointment appointment = new Appointment();
        appointment.setClient(client);
        appointment.setMaster(master);
        appointment.setSpaService(service);
        appointment.setStartAt(LocalDateTime.now().plusDays(2));
        appointment.setEndAt(LocalDateTime.now().plusDays(2).plusMinutes(service.getDurationMinutes()));
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setStatus(AppointmentStatus.BOOKED);
        appointments.save(appointment);

        AppUser anotherMaster = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        Appointment clientAppointment = new Appointment();
        clientAppointment.setClient(master);
        clientAppointment.setMaster(anotherMaster);
        clientAppointment.setSpaService(service);
        clientAppointment.setStartAt(LocalDateTime.now().plusDays(3));
        clientAppointment.setEndAt(LocalDateTime.now().plusDays(3).plusMinutes(service.getDurationMinutes()));
        clientAppointment.setCreatedAt(LocalDateTime.now());
        clientAppointment.setStatus(AppointmentStatus.BOOKED);
        appointments.save(clientAppointment);

        mockMvc.perform(delete("/api/masters/" + masterId)
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isOk());

        org.junit.jupiter.api.Assertions.assertFalse(users.existsById(masterId));
        org.junit.jupiter.api.Assertions.assertTrue(appointments.findByMaster_IdOrderByStartAtAsc(masterId).isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(appointments.findByClient_IdOrderByStartAtDesc(masterId).isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(schedulesForMasterIsEmpty(masterId));
    }

    @Test
    void concurrentRequestsCannotBookSameMasterAndTime() throws Exception {
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        LocalDate date = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        String body = "{\"serviceId\":" + service.getId() + ",\"masterId\":" + master.getId()
                + ",\"date\":\"" + date + "\",\"time\":\"09:00\"}";
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            var request = (java.util.concurrent.Callable<Integer>) () -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/appointments")
                                .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT"))
                                .with(SecurityMockMvcRequestPostProcessors.csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn().getResponse().getStatus();
            };
            Future<Integer> first = executor.submit(request);
            Future<Integer> second = executor.submit(request);
            ready.await();
            start.countDown();
            int firstStatus = first.get();
            int secondStatus = second.get();
            org.junit.jupiter.api.Assertions.assertTrue(
                    (firstStatus == 200 && secondStatus == 409) || (firstStatus == 409 && secondStatus == 200));
            org.junit.jupiter.api.Assertions.assertEquals(1, appointments.count());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void adminCannotShortenScheduleWhenItWouldConflictWithBooking() throws Exception {
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        AppUser client = users.findByEmailIgnoreCase("client@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        MasterSchedule schedule = schedules.findByMaster_IdAndDayOfWeek(master.getId(), DayOfWeek.MONDAY.getValue()).orElseThrow();
        LocalDate date = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        Appointment appointment = new Appointment();
        appointment.setClient(client);
        appointment.setMaster(master);
        appointment.setSpaService(service);
        appointment.setStartAt(date.atTime(9, 0));
        appointment.setEndAt(date.atTime(9, 0).plusMinutes(service.getDurationMinutes()));
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setStatus(AppointmentStatus.BOOKED);
        appointments.save(appointment);

        mockMvc.perform(put("/api/schedules/" + schedule.getId())
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"masterId\":" + master.getId() + ",\"dayOfWeek\":1,\"startTime\":\"10:00\",\"endTime\":\"18:00\"}"))
                .andExpect(status().isConflict());
    }



    @Test
    void adminCanManageServiceAndSchedule() throws Exception {
        String serviceBody = "{\"name\":\"Тестовая процедура\",\"description\":\"Описание\",\"durationMinutes\":30,\"price\":1200,\"active\":true}";
        String serviceResponse = mockMvc.perform(post("/api/services")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(serviceBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long serviceId = objectMapper.readTree(serviceResponse).get("id").asLong();

        mockMvc.perform(put("/api/services/" + serviceId)
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Тестовая процедура\",\"description\":\"Изменено\",\"durationMinutes\":60,\"price\":1500,\"active\":true}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/services/" + serviceId)
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isOk());

        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        String scheduleResponse = mockMvc.perform(post("/api/schedules")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"masterId\":" + master.getId() + ",\"dayOfWeek\":7,\"startTime\":\"09:00\",\"endTime\":\"18:00\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long scheduleId = objectMapper.readTree(scheduleResponse).get("id").asLong();

        mockMvc.perform(put("/api/schedules/" + scheduleId)
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"masterId\":" + master.getId() + ",\"dayOfWeek\":7,\"startTime\":\"09:30\",\"endTime\":\"18:00\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/schedules/" + scheduleId)
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isOk());
    }

    @Test
    void authenticatedUsersCanReadTheirAppointmentsAndSchedules() throws Exception {
        mockMvc.perform(get("/api/appointments")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/appointments")
                        .with(SecurityMockMvcRequestPostProcessors.user("master@example.ru").roles("MASTER")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/appointments")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/schedules")
                        .with(SecurityMockMvcRequestPostProcessors.user("master@example.ru").roles("MASTER")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/masters")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/users")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void clientCanCancelOwnFutureAppointment() throws Exception {
        AppUser client = users.findByEmailIgnoreCase("client@example.ru").orElseThrow();
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        LocalDateTime start = LocalDateTime.now().plusDays(2);
        Appointment appointment = new Appointment();
        appointment.setClient(client);
        appointment.setMaster(master);
        appointment.setSpaService(service);
        appointment.setStartAt(start);
        appointment.setEndAt(start.plusMinutes(service.getDurationMinutes()));
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setStatus(AppointmentStatus.BOOKED);
        appointment = appointments.save(appointment);

        mockMvc.perform(post("/api/appointments/" + appointment.getId() + "/cancel")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals(AppointmentStatus.CANCELLED,
                appointments.findById(appointment.getId()).orElseThrow().getStatus());
    }

    @Test
    void apiReturnsCurrentUserAndFreeSlots() throws Exception {
        AppUser master = users.findByEmailIgnoreCase("master@example.ru").orElseThrow();
        SpaService service = services.findAll().get(0);
        LocalDate date = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        mockMvc.perform(get("/api/auth/me")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("client@example.ru"));
        mockMvc.perform(get("/api/slots")
                        .param("serviceId", service.getId().toString())
                        .param("masterId", master.getId().toString())
                        .param("date", date.toString())
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT")))
                .andExpect(status().isOk());
    }


    @Test
    void loginUsesDatabaseAccountAndPasswordHash() throws Exception {
        mockMvc.perform(post("/login")
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("email", "admin@example.ru")
                        .param("password", "admin123"))
                .andExpect(status().isNoContent());
    }

    @Test
    void homePageRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "/login.html"));
    }


    @Test
    void csrfEndpointIsAvailableAndProtectedPageRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/app.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "/login.html"));
    }

    @Test
    void logoutEndsSession() throws Exception {
        mockMvc.perform(post("/logout")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void demoInitializerDoesNotDuplicateExistingData() {
        long userCount = users.count();
        long serviceCount = services.count();
        dataInitializer.run(null);
        org.junit.jupiter.api.Assertions.assertEquals(userCount, users.count());
        org.junit.jupiter.api.Assertions.assertEquals(serviceCount, services.count());
    }


    @Test
    void clientCanUpdatePersonalInformation() throws Exception {
        mockMvc.perform(put("/api/auth/profile")
                        .with(SecurityMockMvcRequestPostProcessors.user("client@example.ru").roles("CLIENT"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Иван Новиков\",\"phone\":\"+79991112233\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Иван Новиков"))
                .andExpect(jsonPath("$.phone").value("+79991112233"));
    }


    @Test
    void adminCanAssignMasterRoleToRegisteredUser() throws Exception {
        AppUser user = new AppUser();
        user.setEmail("new-master@example.ru");
        user.setFullName("Новый мастер");
        user.setPasswordHash("test-hash");
        user.setRole(Role.CLIENT);
        user.setCreatedAt(LocalDateTime.now());
        user = users.save(user);
        Long userId = user.getId();

        mockMvc.perform(patch("/api/users/" + userId + "/role")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin@example.ru").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MASTER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MASTER"));
    }

    private boolean schedulesForMasterIsEmpty(Long masterId) {
        return schedules.findByMaster_IdOrderByDayOfWeek(masterId).isEmpty();
    }


}
