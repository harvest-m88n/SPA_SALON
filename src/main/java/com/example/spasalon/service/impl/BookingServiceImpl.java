package com.example.spasalon.service.impl;

import com.example.spasalon.dto.*;
import com.example.spasalon.exception.BusinessException;
import com.example.spasalon.mapper.SalonMapper;
import com.example.spasalon.model.*;
import com.example.spasalon.repository.AppointmentRepository;
import com.example.spasalon.repository.MasterScheduleRepository;
import com.example.spasalon.repository.SpaServiceRepository;
import com.example.spasalon.repository.UserRepository;
import com.example.spasalon.service.BookingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class BookingServiceImpl implements BookingService {
    private final UserRepository users;
    private final SpaServiceRepository services;
    private final MasterScheduleRepository schedules;
    private final AppointmentRepository appointments;
    private final SalonMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleResponse> schedules(String email, String query, String sort) {
        AppUser user = getUser(email);
        List<MasterSchedule> source = user.getRole() == Role.MASTER
                ? schedules.findByMaster_IdOrderByDayOfWeek(user.getId())
                : schedules.findAll();
        String search = normalizeMasterName(query);
        return source.stream()
                .filter(schedule -> matchesMasterName(schedule.getMaster().getFullName(), search))
                .sorted(scheduleComparator(sort))
                .map(mapper::toResponse)
                .toList();
    }

    private boolean matchesMasterName(String fullName, String query) {
        if (query.isBlank()) {
            return true;
        }
        String normalizedName = normalizeMasterName(fullName);
        return Arrays.stream(query.split("\\s+")).allMatch(normalizedName::contains);
    }

    private String normalizeMasterName(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replace('ё', 'е').strip();
    }

    private Comparator<MasterSchedule> scheduleComparator(String value) {
        String requested = value == null ? "" : value;
        boolean descending = requested.endsWith("Desc");
        String key = descending ? requested.substring(0, requested.length() - 4) : requested;
        Comparator<MasterSchedule> comparator = switch (key) {
            case "day" -> Comparator.comparing(MasterSchedule::getDayOfWeek)
                    .thenComparing(item -> item.getMaster().getFullName(), String.CASE_INSENSITIVE_ORDER);
            default -> Comparator.comparing((MasterSchedule item) -> item.getMaster().getFullName(),
                            String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(MasterSchedule::getDayOfWeek);
        };
        return descending ? comparator.reversed() : comparator;
    }

    @Override
    @Transactional
    public ScheduleResponse createSchedule(ScheduleRequest request) {
        AppUser master = getMasterForUpdate(request.masterId());
        validateScheduleTime(request.startTime(), request.endTime());
        if (schedules.findByMaster_IdAndDayOfWeek(master.getId(), request.dayOfWeek()).isPresent()) {
            throw conflict("Для этого мастера расписание на выбранный день уже задано");
        }
        MasterSchedule schedule = new MasterSchedule();
        mapper.update(schedule, request, master);
        log.info("Добавлено расписание мастера id={}, день={}", master.getId(), request.dayOfWeek());
        return mapper.toResponse(schedules.save(schedule));
    }

    @Override
    @Transactional
    public ScheduleResponse updateSchedule(Long id, ScheduleRequest request) {
        MasterSchedule schedule = schedules.findById(id)
                .orElseThrow(() -> notFound("Расписание не найдено"));
        lockMasters(schedule.getMaster().getId(), request.masterId());
        AppUser master = getMaster(request.masterId());
        validateScheduleTime(request.startTime(), request.endTime());

        boolean changedOwnerOrDay = !schedule.getMaster().getId().equals(master.getId())
                || !schedule.getDayOfWeek().equals(request.dayOfWeek());
        if (changedOwnerOrDay) {
            ensureNoFutureAppointmentsOnDay(schedule.getMaster().getId(), schedule.getDayOfWeek());
            ensureNoFutureAppointmentsOnDay(master.getId(), request.dayOfWeek());
        }
        if (schedules.existsByMaster_IdAndDayOfWeekAndIdNot(master.getId(), request.dayOfWeek(), id)) {
            throw conflict("Для этого мастера расписание на выбранный день уже задано");
        }
        ensureAppointmentsFitSchedule(master.getId(), request.dayOfWeek(), request.startTime(), request.endTime());
        mapper.update(schedule, request, master);
        log.info("Изменено расписание id={}", id);
        return mapper.toResponse(schedule);
    }

    @Override
    @Transactional
    public void deleteSchedule(Long id) {
        MasterSchedule schedule = schedules.findById(id)
                .orElseThrow(() -> notFound("Расписание не найдено"));
        getMasterForUpdate(schedule.getMaster().getId());
        ensureNoFutureAppointmentsOnDay(schedule.getMaster().getId(), schedule.getDayOfWeek());
        schedules.delete(schedule);
        log.info("Удалено расписание id={}", id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SlotResponse> availableSlots(Long serviceId, Long masterId, LocalDate date) {
        SpaService service = getService(serviceId);
        validateServiceDuration(service.getDurationMinutes());
        if (!service.isActive()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Эта услуга сейчас недоступна");
        }
        AppUser master = getMaster(masterId);
        if (date.isBefore(LocalDate.now())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Нельзя выбрать дату в прошлом");
        }
        return findAvailableSlots(service, master, date);
    }

    @Override
    @Transactional
    public AppointmentResponse book(String email, AppointmentRequest request) {
        AppUser client = getUser(email);
        SpaService service = getService(request.serviceId());
        validateServiceDuration(service.getDurationMinutes());
        if (!service.isActive()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Эта услуга сейчас недоступна");
        }

        AppUser master = getMasterForUpdate(request.masterId());
        List<SlotResponse> slots = findAvailableSlots(service, master, request.date());
        if (slots.stream().noneMatch(slot -> slot.time().equals(request.time()))) {
            throw conflict("Выбранное время уже занято или недоступно");
        }

        LocalDateTime start = request.date().atTime(request.time());
        Appointment appointment = new Appointment();
        appointment.setClient(client);
        appointment.setMaster(master);
        appointment.setSpaService(service);
        appointment.setStartAt(start);
        appointment.setEndAt(start.plusMinutes(service.getDurationMinutes()));
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setStatus(AppointmentStatus.BOOKED);
        Appointment saved = appointments.save(appointment);
        log.info("Создана запись id={}, clientId={}, masterId={}", saved.getId(), client.getId(), master.getId());
        return mapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppointmentResponse> appointments(String email, String query, String sort) {
        AppUser user = getUser(email);
        Sort order = sort(sort, Map.of("date", "startAt", "created", "createdAt"), "startAt");
        List<Appointment> result;
        if (user.getRole() == Role.CLIENT) {
            result = appointments.findByClient_IdOrderByStartAtDesc(user.getId());
        } else if (user.getRole() == Role.MASTER) {
            result = appointments.findByMaster_IdOrderByStartAtAsc(user.getId());
        } else {
            result = appointments.findAll(order);
        }
        Comparator<Appointment> comparator = sort != null && sort.startsWith("created")
                ? Comparator.comparing(Appointment::getCreatedAt)
                : Comparator.comparing(Appointment::getStartAt);
        if (sort != null && sort.endsWith("Desc")) {
            comparator = comparator.reversed();
        }
        String search = query == null ? "" : query.toLowerCase(Locale.ROOT).strip();
        return result.stream().sorted(comparator)
                .filter(appointment -> search.isEmpty()
                        || appointment.getClient().getFullName().toLowerCase(Locale.ROOT).contains(search)
                        || appointment.getMaster().getFullName().toLowerCase(Locale.ROOT).contains(search)
                        || appointment.getSpaService().getName().toLowerCase(Locale.ROOT).contains(search))
                .map(mapper::toResponse).toList();
    }

    @Override
    @Transactional
    public AppointmentResponse updateAppointmentStatus(String email, Long appointmentId, AppointmentStatus status) {
        AppUser user = getUser(email);
        Appointment appointment = getAppointment(appointmentId);
        if (appointment.getStatus() != AppointmentStatus.BOOKED) {
            throw conflict("Статус этой записи уже изменён");
        }
        if (user.getRole() == Role.MASTER) {
            if (!appointment.getMaster().getId().equals(user.getId())) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "Можно изменять только свои записи");
            }
            if (status != AppointmentStatus.COMPLETED) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Мастер может только завершить процедуру");
            }
        } else if (user.getRole() == Role.ADMIN) {
            if (status == AppointmentStatus.BOOKED) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Нельзя вернуть запись в исходный статус");
            }
        } else {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Недостаточно прав для изменения записи");
        }
        if (status == AppointmentStatus.COMPLETED && LocalDateTime.now().isBefore(appointment.getEndAt())) {
            throw conflict("Процедуру можно завершить только после времени её окончания");
        }
        if (status == AppointmentStatus.CANCELLED && !appointment.getStartAt().isAfter(LocalDateTime.now())) {
            throw conflict("Нельзя отменить уже начавшуюся запись");
        }
        appointment.setStatus(status);
        log.info("Изменён статус записи id={} на {}", appointmentId, status);
        return mapper.toResponse(appointment);
    }

    @Override
    @Transactional
    public void cancelAppointment(String email, Long appointmentId) {
        AppUser client = getUser(email);
        Appointment appointment = getAppointment(appointmentId);
        if (!appointment.getClient().getId().equals(client.getId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Можно отменять только собственные записи");
        }
        if (appointment.getStatus() != AppointmentStatus.BOOKED
                || !appointment.getStartAt().isAfter(LocalDateTime.now())) {
            throw conflict("Эту запись уже нельзя отменить");
        }
        appointment.setStatus(AppointmentStatus.CANCELLED);
        log.info("Клиент отменил запись id={}", appointmentId);
    }

    private List<SlotResponse> findAvailableSlots(SpaService service, AppUser master, LocalDate date) {
        if (date.isBefore(LocalDate.now())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Нельзя выбрать дату в прошлом");
        }
        MasterSchedule schedule = schedules.findByMaster_IdAndDayOfWeek(master.getId(), date.getDayOfWeek().getValue())
                .orElse(null);
        if (schedule == null) {
            return List.of();
        }
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();
        List<Appointment> dayAppointments = appointments
                .findByMaster_IdAndStartAtGreaterThanEqualAndStartAtLessThan(master.getId(), dayStart, dayEnd);
        List<SlotResponse> result = new ArrayList<>();
        LocalTime time = schedule.getStartTime();
        while (!time.plusMinutes(service.getDurationMinutes()).isAfter(schedule.getEndTime())) {
            LocalDateTime start = date.atTime(time);
            LocalDateTime end = start.plusMinutes(service.getDurationMinutes());
            boolean isPast = date.equals(LocalDate.now()) && start.isBefore(LocalDateTime.now());
            boolean isBusy = dayAppointments.stream().anyMatch(appointment ->
                    appointment.getStatus() != AppointmentStatus.CANCELLED
                            && start.isBefore(appointment.getEndAt())
                            && end.isAfter(appointment.getStartAt()));
            if (!isPast && !isBusy) {
                result.add(new SlotResponse(time));
            }
            time = time.plusMinutes(30);
        }
        return result;
    }

    private void ensureNoFutureAppointmentsOnDay(Long masterId, Integer dayOfWeek) {
        boolean hasAppointments = appointments.findByMaster_IdAndStatusAndEndAtGreaterThanEqual(
                        masterId, AppointmentStatus.BOOKED, LocalDateTime.now()).stream()
                .anyMatch(item -> item.getStartAt().getDayOfWeek().getValue() == dayOfWeek);
        if (hasAppointments) {
            throw conflict("Нельзя изменить или удалить расписание: на этот день есть будущие записи");
        }
    }

    private void ensureAppointmentsFitSchedule(Long masterId, Integer dayOfWeek, LocalTime start, LocalTime end) {
        boolean hasConflict = appointments.findByMaster_IdAndStatusAndEndAtGreaterThanEqual(
                        masterId, AppointmentStatus.BOOKED, LocalDateTime.now()).stream()
                .filter(item -> item.getStartAt().getDayOfWeek().getValue() == dayOfWeek)
                .anyMatch(item -> item.getStartAt().toLocalTime().isBefore(start)
                        || item.getEndAt().toLocalTime().isAfter(end));
        if (hasConflict) {
            throw conflict("Новое рабочее время пересекается с существующими записями");
        }
    }

    private void lockMasters(Long firstId, Long secondId) {
        if (firstId.equals(secondId)) {
            getMasterForUpdate(firstId);
            return;
        }
        Long smaller = Math.min(firstId, secondId);
        Long larger = Math.max(firstId, secondId);
        getMasterForUpdate(smaller);
        getMasterForUpdate(larger);
    }

    private AppUser getUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> notFound("Пользователь не найден"));
    }

    private AppUser getMaster(Long id) {
        AppUser master = users.findById(id).orElseThrow(() -> notFound("Мастер не найден"));
        if (master.getRole() != Role.MASTER) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Выбранный пользователь не является мастером");
        }
        return master;
    }

    private AppUser getMasterForUpdate(Long id) {
        AppUser master = users.findByIdForUpdate(id).orElseThrow(() -> notFound("Мастер не найден"));
        if (master.getRole() != Role.MASTER) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Выбранный пользователь не является мастером");
        }
        return master;
    }

    private SpaService getService(Long id) {
        return services.findById(id).orElseThrow(() -> notFound("Услуга не найдена"));
    }

    private Appointment getAppointment(Long id) {
        return appointments.findById(id).orElseThrow(() -> notFound("Запись не найдена"));
    }

    private void validateScheduleTime(LocalTime start, LocalTime end) {
        if (!start.isBefore(end)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Время окончания должно быть позже времени начала");
        }
        if (start.getMinute() % 30 != 0 || end.getMinute() % 30 != 0
                || start.getSecond() != 0 || end.getSecond() != 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Рабочее время должно быть кратно 30 минутам");
        }
    }

    private void validateServiceDuration(Integer duration) {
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
