package com.example.spasalon.service.impl;

import com.example.spasalon.dto.*;
import com.example.spasalon.exception.BusinessException;
import com.example.spasalon.mapper.SalonMapper;
import com.example.spasalon.model.*;
import com.example.spasalon.repository.AppointmentRepository;
import com.example.spasalon.repository.MasterScheduleRepository;
import com.example.spasalon.repository.SpaServiceRepository;
import com.example.spasalon.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CatalogServiceImplTest {
    @Mock private UserRepository users;
    @Mock private SpaServiceRepository services;
    @Mock private MasterScheduleRepository schedules;
    @Mock private AppointmentRepository appointments;
    @Mock private SalonMapper mapper;
    @Mock private SessionRegistry sessionRegistry;
    @Mock private PasswordEncoder passwordEncoder;
    @InjectMocks private CatalogServiceImpl service;

    @Test
    void servicesReturnsActiveServicesForClient() {
        SpaService item = spaService(1L, "Массаж", true);
        when(services.findByActiveTrue(any(Sort.class))).thenReturn(List.of(item));
        when(mapper.toResponse(item)).thenReturn(new ServiceResponse(1L, "Массаж", "Описание", 60,
                new BigDecimal("2500"), true));

        List<ServiceResponse> result = service.services("масс", "name", false);

        assertEquals(1, result.size());
        assertEquals("Массаж", result.get(0).name());
    }

    @Test
    void servicesFiltersBySearchText() {
        SpaService first = spaService(1L, "Массаж", true);
        SpaService second = spaService(2L, "Ароматерапия", true);
        when(services.findByActiveTrue(any(Sort.class))).thenReturn(List.of(first, second));
        when(mapper.toResponse(first)).thenReturn(new ServiceResponse(1L, "Массаж", "Описание", 60,
                new BigDecimal("2500"), true));

        assertEquals(1, service.services("масс", "name", false).size());
    }

    @Test
    void createServiceSavesValidService() {
        ServiceRequest request = new ServiceRequest("Массаж", "Описание", 60, new BigDecimal("2500"), true);
        SpaService item = spaService(1L, "Массаж", true);
        when(services.existsByNameIgnoreCase("Массаж")).thenReturn(false);
        when(services.save(any(SpaService.class))).thenReturn(item);
        when(mapper.toResponse(item)).thenReturn(new ServiceResponse(1L, "Массаж", "Описание", 60,
                new BigDecimal("2500"), true));

        assertEquals("Массаж", service.createService(request).name());
        verify(services).save(any(SpaService.class));
    }

    @Test
    void createServiceRejectsDuplicateName() {
        ServiceRequest request = new ServiceRequest("Массаж", "Описание", 60, new BigDecimal("2500"), true);
        when(services.existsByNameIgnoreCase("Массаж")).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.createService(request)).getStatus());
    }

    @Test
    void createServiceRejectsUnsupportedDuration() {
        ServiceRequest request = new ServiceRequest("Массаж", "Описание", 45, new BigDecimal("2500"), true);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.createService(request)).getStatus());
    }

    @Test
    void updateServiceRejectsDuplicateName() {
        SpaService item = spaService(1L, "Старое название", true);
        ServiceRequest request = new ServiceRequest("Массаж", "Описание", 60, new BigDecimal("2500"), true);
        when(services.findById(1L)).thenReturn(Optional.of(item));
        when(services.existsByNameIgnoreCaseAndIdNot("Массаж", 1L)).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateService(1L, request)).getStatus());
    }

    @Test
    void updateServiceChangesExistingService() {
        SpaService item = spaService(1L, "Старое название", true);
        ServiceRequest request = new ServiceRequest("Новое название", "Описание", 90,
                new BigDecimal("3000"), true);
        when(services.findById(1L)).thenReturn(Optional.of(item));
        when(services.existsByNameIgnoreCaseAndIdNot("Новое название", 1L)).thenReturn(false);
        when(mapper.toResponse(item)).thenReturn(new ServiceResponse(1L, "Новое название", "Описание", 90,
                new BigDecimal("3000"), true));

        assertEquals("Новое название", service.updateService(1L, request).name());
        verify(mapper).update(item, request);
    }

    @Test
    void deleteServiceRejectsServiceUsedInAppointments() {
        when(services.findById(1L)).thenReturn(Optional.of(spaService(1L, "Массаж", true)));
        when(appointments.existsBySpaService_Id(1L)).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.deleteService(1L)).getStatus());
        verify(services, never()).delete(any());
    }

    @Test
    void deleteServiceRemovesUnusedService() {
        SpaService item = spaService(1L, "Массаж", true);
        when(services.findById(1L)).thenReturn(Optional.of(item));
        when(appointments.existsBySpaService_Id(1L)).thenReturn(false);
        service.deleteService(1L);
        verify(services).delete(item);
    }

    @Test
    void mastersReturnsOnlyMasters() {
        AppUser master = user(2L, "Анна", Role.MASTER);
        when(users.findByRole(Role.MASTER)).thenReturn(List.of(master));
        when(mapper.toMasterResponse(master)).thenReturn(new MasterResponse(2L, "Анна"));
        assertEquals("Анна", service.masters().get(0).fullName());
    }

    @Test
    void changeRoleRejectsDemotingLastAdmin() {
        AppUser admin = user(1L, "admin", Role.ADMIN);
        when(users.findByEmailIgnoreCase("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(admin));
        when(users.findByRole(Role.ADMIN)).thenReturn(List.of(admin));
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.changeRole("admin", 1L, Role.CLIENT)).getStatus());
    }

    @Test
    void adminCannotChangeOwnRole() {
        AppUser admin = user(1L, "admin", Role.ADMIN);
        when(users.findByEmailIgnoreCase("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(admin));
        when(users.findByRole(Role.ADMIN)).thenReturn(List.of(admin, user(2L, "other", Role.ADMIN)));
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.changeRole("admin", 1L, Role.CLIENT)).getStatus());
    }

    @Test
    void masterCannotLoseRoleWhileUnfinishedBookingsExist() {
        AppUser admin = user(1L, "admin", Role.ADMIN);
        AppUser master = user(2L, "master", Role.MASTER);
        when(users.findByEmailIgnoreCase("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(appointments.existsByMaster_IdAndStatus(2L, AppointmentStatus.BOOKED)).thenReturn(true);

        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.changeRole("admin", 2L, Role.CLIENT)).getStatus());
        verify(schedules, never()).deleteAllByMaster_Id(2L);
    }

    @Test
    void changingMasterRoleRemovesItsScheduleWhenNoFutureBookingsExist() {
        AppUser admin = user(1L, "admin", Role.ADMIN);
        AppUser master = user(2L, "master", Role.MASTER);
        when(users.findByEmailIgnoreCase("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(appointments.existsByMaster_IdAndStatus(2L, AppointmentStatus.BOOKED)).thenReturn(false);
        when(mapper.toResponse(master)).thenReturn(new UserResponse(2L, "master", "master", "", Role.CLIENT,
                LocalDateTime.now()));

        assertEquals(Role.CLIENT, service.changeRole("admin", 2L, Role.CLIENT).role());
        verify(schedules).deleteAllByMaster_Id(2L);
    }


    @Test
    void changingRoleExpiresExistingSessionsOfThatUser() {
        AppUser admin = user(1L, "admin", Role.ADMIN);
        AppUser master = user(2L, "master", Role.MASTER);
        UserDetails principal = User.withUsername("master").password("password").roles("MASTER").build();
        SessionInformation session = mock(SessionInformation.class);
        when(users.findByEmailIgnoreCase("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        when(appointments.existsByMaster_IdAndStatus(2L, AppointmentStatus.BOOKED)).thenReturn(false);
        when(sessionRegistry.getAllPrincipals()).thenReturn(List.of(principal));
        when(sessionRegistry.getAllSessions(principal, false)).thenReturn(List.of(session));
        when(mapper.toResponse(master)).thenReturn(new UserResponse(2L, "master", "master", "", Role.CLIENT,
                LocalDateTime.now()));

        service.changeRole("admin", 2L, Role.CLIENT);

        verify(session).expireNow();
    }


    @Test
    void changingRoleIgnoresSessionsBelongingToOtherPrincipals() {
        AppUser admin = user(1L, "admin", Role.ADMIN);
        AppUser client = user(2L, "client", Role.CLIENT);
        UserDetails anotherUser = User.withUsername("another-user").password("password").roles("CLIENT").build();
        when(users.findByEmailIgnoreCase("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(client));
        when(sessionRegistry.getAllPrincipals()).thenReturn(List.of("anonymous", anotherUser));
        when(mapper.toResponse(client)).thenReturn(new UserResponse(2L, "client", "client", "", Role.MASTER,
                LocalDateTime.now()));

        service.changeRole("admin", 2L, Role.MASTER);

        verify(sessionRegistry, never()).getAllSessions(any(), anyBoolean());
    }

    @Test
    void keepingSameRoleDoesNotExpireSessions() {
        AppUser admin = user(1L, "admin", Role.ADMIN);
        AppUser client = user(2L, "client", Role.CLIENT);
        when(users.findByEmailIgnoreCase("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(client));
        when(mapper.toResponse(client)).thenReturn(new UserResponse(2L, "client", "client", "", Role.CLIENT,
                LocalDateTime.now()));

        service.changeRole("admin", 2L, Role.CLIENT);

        verify(sessionRegistry, never()).getAllPrincipals();
    }

    @Test
    void deleteMasterRemovesAppointmentsSchedulesAndUser() {
        AppUser master = user(2L, "master", Role.MASTER);
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(master));
        service.deleteMaster(2L);
        verify(appointments).deleteAllByMaster_Id(2L);
        verify(appointments).deleteAllByClient_Id(2L);
        verify(schedules).deleteAllByMaster_Id(2L);
        verify(users).delete(master);
    }

    @Test
    void deleteMasterRejectsNonMaster() {
        AppUser client = user(2L, "client", Role.CLIENT);
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(client));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.deleteMaster(2L)).getStatus());
    }

    @Test
    void statisticsCalculatesAverageWaitingTime() {
        Appointment appointment = new Appointment();
        appointment.setStatus(AppointmentStatus.BOOKED);
        appointment.setCreatedAt(LocalDateTime.now().minusHours(2));
        appointment.setStartAt(LocalDateTime.now().minusHours(1));
        when(appointments.findAll()).thenReturn(List.of(appointment));
        when(users.count()).thenReturn(3L);
        when(appointments.countByStatus(AppointmentStatus.BOOKED)).thenReturn(1L);
        when(appointments.countByStatus(AppointmentStatus.COMPLETED)).thenReturn(0L);
        when(appointments.countByStatus(AppointmentStatus.CANCELLED)).thenReturn(0L);

        StatisticsResponse result = service.statistics();

        assertEquals(3L, result.totalUsers());
        assertTrue(result.averageWaitingMinutes() >= 59 && result.averageWaitingMinutes() <= 60);
    }


    @Test
    void adminCanSeeInactiveServices() {
        SpaService item = spaService(1L, "Скрытая услуга", false);
        when(services.findAll(any(Sort.class))).thenReturn(List.of(item));
        when(mapper.toResponse(item)).thenReturn(new ServiceResponse(1L, "Скрытая услуга", "Описание", 60,
                new BigDecimal("2500"), false));

        assertFalse(service.services(null, "name", true).get(0).active());
        verify(services).findAll(any(Sort.class));
    }

    @Test
    void adminCanCreateUserWithNormalizedEmailAndEncodedPassword() {
        AdminUserCreateRequest request = new AdminUserCreateRequest(
                "  Новый мастер  ", " NEW-MASTER@EXAMPLE.RU ", "password123", "+79990000000", Role.MASTER);
        when(users.existsByEmailIgnoreCase("new-master@example.ru")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded-password");
        when(users.save(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser saved = invocation.getArgument(0);
            saved.setId(15L);
            return saved;
        });
        when(mapper.toResponse(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser saved = invocation.getArgument(0);
            return new UserResponse(saved.getId(), saved.getFullName(), saved.getEmail(), saved.getPhone(),
                    saved.getRole(), saved.getCreatedAt());
        });

        UserResponse result = service.createUser(request);

        assertEquals("Новый мастер", result.fullName());
        assertEquals("new-master@example.ru", result.email());
        assertEquals(Role.MASTER, result.role());
        verify(passwordEncoder).encode("password123");
        verify(users).save(argThat(saved -> saved.getPasswordHash().equals("encoded-password")
                && saved.getRole() == Role.MASTER));
    }

    @Test
    void adminCannotCreateUserWithExistingEmail() {
        AdminUserCreateRequest request = new AdminUserCreateRequest(
                "Новый клиент", "client@example.ru", "password123", "", Role.CLIENT);
        when(users.existsByEmailIgnoreCase("client@example.ru")).thenReturn(true);

        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.createUser(request)).getStatus());
        verify(users, never()).save(any(AppUser.class));
    }

    @Test
    void usersCanBeSearchedByNameOrEmail() {
        AppUser first = user(1L, "Иван Петров", Role.CLIENT);
        first.setEmail("ivan@example.ru");
        AppUser second = user(2L, "Анна Соколова", Role.MASTER);
        second.setEmail("anna@example.ru");
        when(users.findAll(any(Sort.class))).thenReturn(List.of(first, second));
        when(mapper.toResponse(first)).thenReturn(new UserResponse(1L, "Иван Петров", "ivan@example.ru", "",
                Role.CLIENT, LocalDateTime.now()));

        assertEquals(1, service.users("ivan@", "name").size());
    }

    @Test
    void statisticsReturnsZeroAverageWhenThereAreNoAppointments() {
        when(appointments.findAll()).thenReturn(List.of());
        when(users.count()).thenReturn(2L);
        when(appointments.countByStatus(AppointmentStatus.BOOKED)).thenReturn(0L);
        when(appointments.countByStatus(AppointmentStatus.COMPLETED)).thenReturn(0L);
        when(appointments.countByStatus(AppointmentStatus.CANCELLED)).thenReturn(0L);

        assertEquals(0, service.statistics().averageWaitingMinutes());
    }

    @Test
    void changeRolePromotesClientToMaster() {
        AppUser admin = user(1L, "admin", Role.ADMIN);
        AppUser client = user(2L, "client", Role.CLIENT);
        when(users.findByEmailIgnoreCase("admin")).thenReturn(Optional.of(admin));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(client));
        when(mapper.toResponse(client)).thenReturn(new UserResponse(2L, "client", "client", "", Role.MASTER,
                LocalDateTime.now()));

        assertEquals(Role.MASTER, service.changeRole("admin", 2L, Role.MASTER).role());
        verify(schedules, never()).deleteAllByMaster_Id(2L);
    }

    private AppUser user(Long id, String name, Role role) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setFullName(name);
        user.setEmail(name);
        user.setRole(role);
        return user;
    }

    private SpaService spaService(Long id, String name, boolean active) {
        SpaService item = new SpaService();
        item.setId(id);
        item.setName(name);
        item.setDescription("Описание");
        item.setDurationMinutes(60);
        item.setPrice(new BigDecimal("2500"));
        item.setActive(active);
        return item;
    }
}
