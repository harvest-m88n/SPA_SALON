package com.example.spasalon.config;

import com.example.spasalon.model.*;
import com.example.spasalon.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {
    private final UserRepository users;
    private final SpaServiceRepository services;
    private final MasterScheduleRepository schedules;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.demo-data:true}")
    private boolean demoData;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!demoData) {
            return;
        }
        createUser("admin@example.ru", "Администратор", "admin123", Role.ADMIN);
        AppUser master = createUser("master@example.ru", "Анна Соколова", "master123", Role.MASTER);
        createUser("client@example.ru", "Иван Петров", "client123", Role.CLIENT);
        createServices();
        createSchedule(master);
    }

    private AppUser createUser(String email, String name, String password, Role role) {
        return users.findByEmailIgnoreCase(email).orElseGet(() -> {
            AppUser user = new AppUser();
            user.setEmail(email);
            user.setFullName(name);
            user.setPasswordHash(passwordEncoder.encode(password));
            user.setRole(role);
            user.setPhone("");
            user.setCreatedAt(LocalDateTime.now());
            return users.save(user);
        });
    }

    private void createServices() {
        if (services.count() > 0) {
            return;
        }
        addService("Классический массаж", "Расслабляющий массаж всего тела", 60, "2500.00");
        addService("Уход за лицом", "Базовая процедура ухода за кожей лица", 60, "2200.00");
        addService("Ароматерапия", "Расслабляющая процедура с эфирными маслами", 30, "1500.00");
    }

    private void addService(String name, String description, int duration, String price) {
        SpaService service = new SpaService();
        service.setName(name);
        service.setDescription(description);
        service.setDurationMinutes(duration);
        service.setPrice(new BigDecimal(price));
        service.setActive(true);
        services.save(service);
    }

    private void createSchedule(AppUser master) {
        for (int day = DayOfWeek.MONDAY.getValue(); day <= DayOfWeek.SATURDAY.getValue(); day++) {
            if (schedules.findByMaster_IdAndDayOfWeek(master.getId(), day).isEmpty()) {
                MasterSchedule schedule = new MasterSchedule();
                schedule.setMaster(master);
                schedule.setDayOfWeek(day);
                schedule.setStartTime(LocalTime.of(9, 0));
                schedule.setEndTime(LocalTime.of(18, 0));
                schedules.save(schedule);
            }
        }
    }
}
