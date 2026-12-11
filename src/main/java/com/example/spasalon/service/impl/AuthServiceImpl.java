package com.example.spasalon.service.impl;

import com.example.spasalon.dto.ProfileRequest;
import com.example.spasalon.dto.RegisterRequest;
import com.example.spasalon.dto.UserResponse;
import com.example.spasalon.exception.BusinessException;
import com.example.spasalon.mapper.SalonMapper;
import com.example.spasalon.model.AppUser;
import com.example.spasalon.model.Role;
import com.example.spasalon.repository.UserRepository;
import com.example.spasalon.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final SalonMapper mapper;

    @Override
    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new BusinessException(HttpStatus.CONFLICT, "Пользователь с таким email уже существует");
        }
        AppUser user = new AppUser();
        user.setFullName(request.fullName().strip());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setPhone(request.phone());
        user.setRole(Role.CLIENT);
        user.setCreatedAt(LocalDateTime.now());
        AppUser saved = users.save(user);
        log.info("Зарегистрирован клиент id={}", saved.getId());
        return mapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse me(String email) {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Пользователь не найден"));
        return mapper.toResponse(user);
    }

    @Override
    @Transactional
    public UserResponse updateProfile(String email, ProfileRequest request) {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Пользователь не найден"));
        user.setFullName(request.fullName().strip());
        user.setPhone(request.phone() == null ? "" : request.phone().strip());
        log.info("Пользователь обновил профиль id={}", user.getId());
        return mapper.toResponse(user);
    }
}
