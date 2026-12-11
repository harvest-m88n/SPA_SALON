package com.example.spasalon.repository;

import com.example.spasalon.model.Appointment;
import com.example.spasalon.model.AppointmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    List<Appointment> findByClient_IdOrderByStartAtDesc(Long clientId);
    List<Appointment> findByMaster_IdOrderByStartAtAsc(Long masterId);
    List<Appointment> findByMaster_IdAndStartAtGreaterThanEqualAndStartAtLessThan(
            Long masterId, LocalDateTime start, LocalDateTime end);
    List<Appointment> findByMaster_IdAndStatusAndEndAtGreaterThanEqual(
            Long masterId, AppointmentStatus status, LocalDateTime end);
    boolean existsBySpaService_Id(Long serviceId);
    boolean existsByMaster_IdAndStatus(Long masterId, AppointmentStatus status);
    long countByStatus(AppointmentStatus status);
    void deleteAllByMaster_Id(Long masterId);
    void deleteAllByClient_Id(Long clientId);
}
