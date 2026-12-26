package com.example.islab1.repository;

import com.example.islab1.entity.Coordinates;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CoordinatesRepository extends JpaRepository<Coordinates, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Coordinates c where c.id = :id")
    Optional<Coordinates> findByIdForUpdate(@Param("id") Long id);
}
