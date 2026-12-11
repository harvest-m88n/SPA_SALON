package com.example.spasalon.controller;

import com.example.spasalon.dto.ProfileRequest;
import com.example.spasalon.dto.RegisterRequest;
import com.example.spasalon.dto.UserResponse;
import com.example.spasalon.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Авторизация")
public class AuthController {
    private final AuthService authService;

    @GetMapping("/csrf")
    @Operation(summary = "Получить CSRF-токен")
    public String csrf(CsrfToken token) {
        return token.getToken();
    }

    @PostMapping("/register")
    @Operation(summary = "Регистрация клиента")
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @GetMapping("/me")
    @Operation(summary = "Информация о текущем пользователе")
    public UserResponse me(@AuthenticationPrincipal UserDetails user) {
        return authService.me(user.getUsername());
    }

    @PutMapping("/profile")
    @Operation(summary = "Изменить личную информацию")
    public UserResponse updateProfile(@Valid @RequestBody ProfileRequest request,
                                      @AuthenticationPrincipal UserDetails user) {
        return authService.updateProfile(user.getUsername(), request);
    }
}
