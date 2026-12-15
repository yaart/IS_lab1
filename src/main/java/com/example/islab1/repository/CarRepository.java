package com.example.islab1.repository;

import com.example.islab1.entity.Car;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CarRepository extends JpaRepository<Car, Long> {
    List<Car> findAllByName(String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Car c where c.id = :id")
    Optional<Car> findByIdForUpdate(@Param("id") Long id);

    @Query("select c from Car c where c.name is not null and lower(trim(c.name)) = :normalized order by c.id asc")
    List<Car> findAllByNormalizedName(@Param("normalized") String normalized);

    @Query("select c from Car c where c.name is not null and lower(trim(c.name)) in :normalizedNames order by c.id asc")
    List<Car> findAllByNormalizedNameIn(@Param("normalizedNames") Collection<String> normalizedNames);
}
