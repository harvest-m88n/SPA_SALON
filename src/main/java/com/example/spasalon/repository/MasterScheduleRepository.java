package com.example.spasalon.repository;

import com.example.spasalon.model.MasterSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MasterScheduleRepository extends JpaRepository<MasterSchedule, Long> {
    Optional<MasterSchedule> findByMaster_IdAndDayOfWeek(Long masterId, Integer dayOfWeek);
    List<MasterSchedule> findByMaster_IdOrderByDayOfWeek(Long masterId);
    boolean existsByMaster_IdAndDayOfWeekAndIdNot(Long masterId, Integer dayOfWeek, Long id);
    void deleteAllByMaster_Id(Long masterId);
}
