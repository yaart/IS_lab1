package com.example.islab1.service;

import com.example.islab1.dto.request.CarRequest;
import com.example.islab1.entity.Car;
import com.example.islab1.repository.CarRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CarService {

    private final CarRepository carRepository;
    private final EntityManager entityManager;

    public Car resolve(CarRequest request) {
        if (request == null) return null;
        if (request.getExistingId() != null) {
            return carRepository.findById(request.getExistingId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Car not found: " + request.getExistingId()));
        }
        return resolveByName(request.getName());
    }

    /**
     * Finds a car by case-insensitive trimmed name or creates it.
     * A PostgreSQL transaction-scoped advisory lock prevents the classic
     * "check, then insert" race even when the caller uses READ_COMMITTED.
     */
    public Car resolveByName(String rawName) {
        String canonicalName = NameNormalizer.canonical(rawName);
        if (canonicalName == null) {
            return null;
        }
        String normalized = NameNormalizer.normalize(canonicalName);
        lockNames(List.of(normalized));

        List<Car> existing = carRepository.findAllByNormalizedName(normalized);
        if (!existing.isEmpty()) {
            Car chosen = existing.stream()
                    .min(Comparator.comparing(Car::getId))
                    .orElseThrow();
            if (existing.size() > 1) {
                log.warn("Legacy duplicate cars with normalized name '{}': {}; using #{}",
                        normalized, existing.stream().map(Car::getId).toList(), chosen.getId());
            }
            return chosen;
        }
        return carRepository.save(Car.builder().name(canonicalName).build());
    }

    public Car getOrCreateLadaKalina() {
        return resolveByName("Lada Kalina");
    }

    /**
     * Must be called inside an active transaction. Locks are acquired in a
     * deterministic order to reduce deadlock probability between imports.
     */
    public void lockNames(Collection<String> normalizedNames) {
        List<String> sorted = normalizedNames.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        for (String name : sorted) {
            entityManager.createNativeQuery(
                            "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(?1))) AS car_name_lock")
                    .setParameter(1, name)
                    .getSingleResult();
        }
    }
}
