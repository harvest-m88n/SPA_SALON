package com.example.spasalon.service.impl;

import com.example.spasalon.dto.*;
import com.example.spasalon.exception.BusinessException;
import com.example.spasalon.mapper.SalonMapper;
import com.example.spasalon.model.*;
import com.example.spasalon.repository.AppointmentRepository;
import com.example.spasalon.repository.MasterScheduleRepository;
import com.example.spasalon.repository.SpaServiceRepository;
import com.example.spasalon.repository.UserRepository;
import com.example.spasalon.service.CatalogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class CatalogServiceImpl implements CatalogService {
    private final UserRepository users;
    private final SpaServiceRepository services;
    private final MasterScheduleRepository schedules;
    private final AppointmentRepository appointments;
    private final SalonMapper mapper;
    private final SessionRegistry sessionRegistry;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional(readOnly = true)
    public List<ServiceResponse> services(String query, String sort, boolean admin) {
        Sort order = sort(sort, Map.of("name", "name", "price", "price", "duration", "durationMinutes"), "name");
        List<SpaService> result = admin ? services.findAll(order) : services.findByActiveTrue(order);
        String search = query == null ? "" : query.toLowerCase(Locale.ROOT).strip();
        return result.stream()
                .filter(service -> search.isEmpty() || service.getName().toLowerCase(Locale.ROOT).contains(search))
                .map(mapper::toResponse).toList();
    }

    @Override
    @Transactional
    public ServiceResponse createService(ServiceRequest request) {
        validateDuration(request.durationMinutes());
        String name = request.name().strip();
        if (services.existsByNameIgnoreCase(name)) {
            throw conflict("Услуга с таким названием уже существует");
        }
        SpaService service = new SpaService();
        mapper.update(service, request);
        service.setName(name);
        SpaService saved = services.save(service);
        log.info("Добавлена услуга id={}", saved.getId());
        return mapper.toResponse(saved);
    }

    @Override
    @Transactional
    public ServiceResponse updateService(Long id, ServiceRequest request) {
        validateDuration(request.durationMinutes());
        SpaService service = services.findById(id).orElseThrow(() -> notFound("Услуга не найдена"));
        String name = request.name().strip();
        if (services.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw conflict("Услуга с таким названием уже существует");
        }
        mapper.update(service, request);
        service.setName(name);
        log.info("Изменена услуга id={}", id);
        return mapper.toResponse(service);
    }

    @Override
    @Transactional
    public void deleteService(Long id) {
        SpaService service = services.findById(id).orElseThrow(() -> notFound("Услуга не найдена"));
        if (appointments.existsBySpaService_Id(id)) {
            throw conflict("Нельзя удалить услугу, по которой уже есть записи. Сделайте её неактивной");
        }
        services.delete(service);
        log.info("Удалена услуга id={}", id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MasterResponse> masters() {
        return users.findByRole(Role.MASTER).stream().map(mapper::toMasterResponse).toList();
    }

    @Override
    @Transactional
    public UserResponse createUser(AdminUserCreateRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw conflict("Пользователь с таким email уже существует");
        }
        AppUser user = new AppUser();
        user.setFullName(request.fullName().strip());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setPhone(request.phone() == null ? "" : request.phone().strip());
        user.setRole(request.role());
        user.setCreatedAt(LocalDateTime.now());
        AppUser saved = users.save(user);
        log.info("Администратор создал пользователя id={} с ролью {}", saved.getId(), saved.getRole());
        return mapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserResponse> users(String query, String sort) {
        Sort order = sort(sort, Map.of("name", "fullName", "email", "email", "date", "createdAt"), "fullName");
        String search = query == null ? "" : query.toLowerCase(Locale.ROOT).strip();
        return users.findAll(order).stream()
                .filter(user -> search.isEmpty()
                        || user.getFullName().toLowerCase(Locale.ROOT).contains(search)
                        || user.getEmail().toLowerCase(Locale.ROOT).contains(search))
                .map(mapper::toResponse).toList();
    }

    @Override
    @Transactional
    public UserResponse changeRole(String currentEmail, Long userId, Role role) {
        AppUser current = users.findByEmailIgnoreCase(currentEmail)
                .orElseThrow(() -> notFound("Пользователь не найден"));
        AppUser target = users.findByIdForUpdate(userId)
                .orElseThrow(() -> notFound("Пользователь не найден"));

        if (target.getRole() == Role.ADMIN && role != Role.ADMIN && users.findByRole(Role.ADMIN).size() == 1) {
            throw conflict("В системе должен остаться хотя бы один администратор");
        }
        if (current.getId().equals(target.getId()) && role != Role.ADMIN) {
            throw conflict("Нельзя изменить собственную роль администратора");
        }
        if (target.getRole() == Role.MASTER && role != Role.MASTER) {
            ensureNoFutureBookings(target.getId());
            schedules.deleteAllByMaster_Id(target.getId());
        }
        boolean roleChanged = target.getRole() != role;
        target.setRole(role);
        if (roleChanged) {
            expireSessionsAfterCommit(target.getId(), target.getEmail());
        }
        log.info("Администратор изменил роль пользователя id={} на {}", userId, role);
        return mapper.toResponse(target);
    }

    @Override
    @Transactional
    public void deleteMaster(Long masterId) {
        AppUser master = users.findByIdForUpdate(masterId)
                .orElseThrow(() -> notFound("Мастер не найден"));
        if (master.getRole() != Role.MASTER) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Можно удалить только пользователя с ролью мастера");
        }
        appointments.deleteAllByMaster_Id(masterId);
        appointments.deleteAllByClient_Id(masterId);
        schedules.deleteAllByMaster_Id(masterId);
        users.delete(master);
        log.info("Удалён мастер id={} вместе с расписанием и связанными записями", masterId);
    }

    @Override
    @Transactional(readOnly = true)
    public StatisticsResponse statistics() {
        List<Appointment> all = appointments.findAll();
        long waitingSum = 0;
        long waitingCount = 0;
        for (Appointment appointment : all) {
            if (appointment.getStatus() != AppointmentStatus.CANCELLED) {
                long minutes = Duration.between(appointment.getCreatedAt(), appointment.getStartAt()).toMinutes();
                if (minutes >= 0) {
                    waitingSum += minutes;
                    waitingCount++;
                }
            }
        }
        return new StatisticsResponse(users.count(), all.size(),
                appointments.countByStatus(AppointmentStatus.BOOKED),
                appointments.countByStatus(AppointmentStatus.COMPLETED),
                appointments.countByStatus(AppointmentStatus.CANCELLED),
                waitingCount == 0 ? 0 : waitingSum / waitingCount);
    }


    private void expireSessionsAfterCommit(Long userId, String email) {
        Runnable expire = () -> {
            for (Object principal : sessionRegistry.getAllPrincipals()) {
                if (principal instanceof UserDetails details
                        && details.getUsername().equalsIgnoreCase(email)) {
                    for (SessionInformation session : sessionRegistry.getAllSessions(principal, false)) {
                        session.expireNow();
                    }
                }
            }
            log.info("Завершены активные сессии пользователя id={}", userId);
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    expire.run();
                }
            });
        } else {
            expire.run();
        }
    }

    private void ensureNoFutureBookings(Long masterId) {
        boolean hasBookings = appointments.existsByMaster_IdAndStatus(masterId, AppointmentStatus.BOOKED);
        if (hasBookings) {
            throw conflict("Нельзя изменить роль мастера: сначала завершите или отмените все его записи");
        }
    }

    private void validateDuration(Integer duration) {
        if (duration == null || (duration != 30 && duration != 60 && duration != 90)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Длительность услуги должна быть 30, 60 или 90 минут");
        }
    }

    private Sort sort(String value, Map<String, String> fields, String defaultField) {
        String requested = value == null ? "" : value;
        boolean descending = requested.endsWith("Desc");
        String key = descending ? requested.substring(0, requested.length() - 4) : requested;
        String field = fields.getOrDefault(key, defaultField);
        return Sort.by(descending ? Sort.Direction.DESC : Sort.Direction.ASC, field);
    }

    private BusinessException notFound(String message) {
        return new BusinessException(HttpStatus.NOT_FOUND, message);
    }

    private BusinessException conflict(String message) {
        return new BusinessException(HttpStatus.CONFLICT, message);
    }
}
