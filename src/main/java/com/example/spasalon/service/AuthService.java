package com.example.spasalon.service;

import com.example.spasalon.dto.ProfileRequest;
import com.example.spasalon.dto.RegisterRequest;
import com.example.spasalon.dto.UserResponse;

public interface AuthService {
    UserResponse register(RegisterRequest request);
    UserResponse me(String email);
    UserResponse updateProfile(String email, ProfileRequest request);
}
