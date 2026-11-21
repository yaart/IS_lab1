package com.example.islab1.repository;

import com.example.islab1.entity.HumanBeing;
import com.example.islab1.entity.WeaponType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface HumanBeingRepository extends JpaRepository<HumanBeing, Integer>,
        JpaSpecificationExecutor<HumanBeing> {

    List<HumanBeing> findByImpactSpeed(float impactSpeed);

    List<HumanBeing> findByImpactSpeedGreaterThan(float impactSpeed);

    @Query("SELECT h FROM HumanBeing h WHERE h.realHero = true AND h.hasToothpick = false")
    List<HumanBeing> findRealHeroesWithoutToothpick();

    List<HumanBeing> findByWeaponTypeIn(List<WeaponType> types);

    List<HumanBeing> findByRealHeroTrueAndCarIsNull();

    long countByCoordinatesId(Long id);

    long countByCarId(Long carId);
}