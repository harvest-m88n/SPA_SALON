package com.example.spasalon.controller;

import com.example.spasalon.dto.*;
import com.example.spasalon.service.BookingService;
import com.example.spasalon.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "SPA-салон")
public class SalonController {
    private final CatalogService catalogService;
    private final BookingService bookingService;

    @GetMapping("/services")
    @Operation(summary = "Список услуг с поиском и сортировкой")
    public List<ServiceResponse> services(@RequestParam(required = false) String q,
                                          @RequestParam(defaultValue = "name") String sort,
                                          @AuthenticationPrincipal UserDetails user) {
        boolean admin = user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        return catalogService.services(q, sort, admin);
    }

    @PostMapping("/services")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Добавить услугу")
    public ServiceResponse createService(@Valid @RequestBody ServiceRequest request) {
        return catalogService.createService(request);
    }

    @PutMapping("/services/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Изменить услугу")
    public ServiceResponse updateService(@PathVariable Long id, @Valid @RequestBody ServiceRequest request) {
        return catalogService.updateService(id, request);
    }

    @DeleteMapping("/services/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Удалить услугу")
    public void deleteService(@PathVariable Long id) {
        catalogService.deleteService(id);
    }

    @GetMapping("/masters")
    @Operation(summary = "Список мастеров")
    public List<MasterResponse> masters() {
        return catalogService.masters();
    }

    @DeleteMapping("/masters/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Удалить мастера вместе с расписанием и записями")
    public void deleteMaster(@PathVariable Long id) {
        catalogService.deleteMaster(id);
    }

    @GetMapping("/slots")
    @Operation(summary = "Свободное время выбранного мастера")
    public List<SlotResponse> slots(@RequestParam Long serviceId, @RequestParam Long masterId, @RequestParam LocalDate date) {
        return bookingService.availableSlots(serviceId, masterId, date);
    }

    @GetMapping("/appointments")
    @Operation(summary = "Записи текущего пользователя или все записи администратора")
    public List<AppointmentResponse> appointments(@RequestParam(required = false) String q,
                                                  @RequestParam(defaultValue = "date") String sort,
                                                  @AuthenticationPrincipal UserDetails user) {
        return bookingService.appointments(user.getUsername(), q, sort);
    }

    @PostMapping("/appointments")
    @PreAuthorize("hasRole('CLIENT')")
    @Operation(summary = "Создать запись клиента")
    public AppointmentResponse book(@Valid @RequestBody AppointmentRequest request, @AuthenticationPrincipal UserDetails user) {
        return bookingService.book(user.getUsername(), request);
    }

    @PostMapping("/appointments/{id}/cancel")
    @PreAuthorize("hasRole('CLIENT')")
    @Operation(summary = "Отменить собственную запись")
    public void cancel(@PathVariable Long id, @AuthenticationPrincipal UserDetails user) {
        bookingService.cancelAppointment(user.getUsername(), id);
    }

    @PatchMapping("/appointments/{id}/status")
    @PreAuthorize("hasAnyRole('MASTER', 'ADMIN')")
    @Operation(summary = "Изменить статус записи")
    public AppointmentResponse updateStatus(@PathVariable Long id, @Valid @RequestBody StatusRequest request,
                                            @AuthenticationPrincipal UserDetails user) {
        return bookingService.updateAppointmentStatus(user.getUsername(), id, request.status());
    }

    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Пользователи системы")
    public List<UserResponse> users(@RequestParam(required = false) String q,
                                    @RequestParam(defaultValue = "name") String sort) {
        return catalogService.users(q, sort);
    }

    @PostMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Создать пользователя от имени администратора")
    public UserResponse createUser(@Valid @RequestBody AdminUserCreateRequest request) {
        return catalogService.createUser(request);
    }

    @PatchMapping("/users/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Изменить роль пользователя")
    public UserResponse changeRole(@PathVariable Long id, @Valid @RequestBody RoleRequest request,
                                   @AuthenticationPrincipal UserDetails user) {
        return catalogService.changeRole(user.getUsername(), id, request.role());
    }

    @GetMapping("/schedules")
    @Operation(summary = "Расписание мастеров с поиском по ФИО и сортировкой по имени и дню недели")
    public List<ScheduleResponse> schedules(@RequestParam(required = false) String q,
                                            @RequestParam(defaultValue = "masterName") String sort,
                                            @AuthenticationPrincipal UserDetails user) {
        return bookingService.schedules(user.getUsername(), q, sort);
    }

    @PostMapping("/schedules")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Добавить рабочее время мастера")
    public ScheduleResponse createSchedule(@Valid @RequestBody ScheduleRequest request) {
        return bookingService.createSchedule(request);
    }

    @PutMapping("/schedules/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Изменить рабочее время мастера")
    public ScheduleResponse updateSchedule(@PathVariable Long id, @Valid @RequestBody ScheduleRequest request) {
        return bookingService.updateSchedule(id, request);
    }

    @DeleteMapping("/schedules/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Удалить рабочее время мастера")
    public void deleteSchedule(@PathVariable Long id) {
        bookingService.deleteSchedule(id);
    }

    @GetMapping("/statistics")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Статистика работы салона")
    public StatisticsResponse statistics() {
        return catalogService.statistics();
    }
}
