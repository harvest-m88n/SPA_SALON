package com.example.spasalon.service;

import com.example.spasalon.dto.*;
import com.example.spasalon.model.Role;

import java.util.List;

public interface CatalogService {
    List<ServiceResponse> services(String query, String sort, boolean admin);
    ServiceResponse createService(ServiceRequest request);
    ServiceResponse updateService(Long id, ServiceRequest request);
    void deleteService(Long id);
    List<MasterResponse> masters();
    List<UserResponse> users(String query, String sort);
    UserResponse createUser(AdminUserCreateRequest request);
    UserResponse changeRole(String currentEmail, Long userId, Role role);
    void deleteMaster(Long masterId);
    StatisticsResponse statistics();
}
