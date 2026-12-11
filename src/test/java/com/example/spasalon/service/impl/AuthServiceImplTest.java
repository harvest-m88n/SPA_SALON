package com.example.spasalon.service.impl;

import com.example.spasalon.dto.ProfileRequest;
import com.example.spasalon.dto.RegisterRequest;
import com.example.spasalon.dto.UserResponse;
import com.example.spasalon.exception.BusinessException;
import com.example.spasalon.mapper.SalonMapper;
import com.example.spasalon.model.AppUser;
import com.example.spasalon.model.Role;
import com.example.spasalon.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {
    @Mock private UserRepository users;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private SalonMapper mapper;
    @InjectMocks private AuthServiceImpl service;

    @Test
    void registerCreatesClientWithEncodedPassword() {
        RegisterRequest request = new RegisterRequest(" Иван Петров ", " IVAN@EXAMPLE.RU ",
                "password123", "+79990000000");
        when(users.existsByEmailIgnoreCase("ivan@example.ru")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded-password");
        when(users.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(mapper.toResponse(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            return new UserResponse(1L, user.getFullName(), user.getEmail(), user.getPhone(), user.getRole(), user.getCreatedAt());
        });

        UserResponse result = service.register(request);

        assertEquals("ivan@example.ru", result.email());
        assertEquals(Role.CLIENT, result.role());
        verify(passwordEncoder).encode("password123");
    }

    @Test
    void registerRejectsExistingEmail() {
        RegisterRequest request = new RegisterRequest("Иван Петров", "ivan@example.ru", "password123", "");
        when(users.existsByEmailIgnoreCase("ivan@example.ru")).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.register(request)).getStatus());
        verify(users, never()).save(any());
    }

    @Test
    void meReturnsUserInformation() {
        AppUser user = new AppUser();
        user.setId(1L);
        user.setFullName("Иван Петров");
        user.setEmail("ivan@example.ru");
        user.setRole(Role.CLIENT);
        user.setCreatedAt(LocalDateTime.now());
        when(users.findByEmailIgnoreCase("ivan@example.ru")).thenReturn(Optional.of(user));
        when(mapper.toResponse(user)).thenReturn(new UserResponse(1L, "Иван Петров", "ivan@example.ru", "", Role.CLIENT,
                user.getCreatedAt()));

        assertEquals("Иван Петров", service.me("ivan@example.ru").fullName());
    }


    @Test
    void updateProfileChangesNameAndPhone() {
        AppUser user = new AppUser();
        user.setId(1L);
        user.setFullName("Старое имя");
        user.setEmail("ivan@example.ru");
        user.setRole(Role.CLIENT);
        when(users.findByEmailIgnoreCase("ivan@example.ru")).thenReturn(Optional.of(user));
        when(mapper.toResponse(user)).thenAnswer(invocation -> new UserResponse(1L, user.getFullName(),
                user.getEmail(), user.getPhone(), user.getRole(), LocalDateTime.now()));

        UserResponse result = service.updateProfile("ivan@example.ru", new ProfileRequest(" Новое имя ", "+79990000000"));

        assertEquals("Новое имя", result.fullName());
        assertEquals("+79990000000", result.phone());
    }

    @Test
    void meReturnsNotFoundForUnknownUser() {
        when(users.findByEmailIgnoreCase("missing@example.ru")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(BusinessException.class,
                () -> service.me("missing@example.ru")).getStatus());
    }
}
