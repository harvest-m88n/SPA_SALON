package com.example.spasalon.repository;

import com.example.spasalon.model.SpaService;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Sort;

import java.util.List;

public interface SpaServiceRepository extends JpaRepository<SpaService, Long> {
    List<SpaService> findByActiveTrue(Sort sort);
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
