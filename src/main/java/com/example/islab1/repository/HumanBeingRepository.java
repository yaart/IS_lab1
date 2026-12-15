package com.example.islab1.repository;

import com.example.islab1.entity.HumanBeing;
import com.example.islab1.entity.WeaponType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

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

    List<HumanBeing> findByCoordinatesIdAndIdNot(Long coordinatesId, Integer id);

    List<HumanBeing> findByCarIdAndIdNot(Long carId, Integer id);

    @Query("select h from HumanBeing h where lower(trim(h.name)) = :normalized order by h.id asc")
    List<HumanBeing> findAllByNormalizedName(@Param("normalized") String normalized);

    @Query("select h from HumanBeing h where lower(trim(h.name)) in :normalizedNames order by h.id asc")
    List<HumanBeing> findAllByNormalizedNameIn(@Param("normalizedNames") Collection<String> normalizedNames);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from HumanBeing h where h.id = :id")
    Optional<HumanBeing> findByIdForUpdate(@Param("id") Integer id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from HumanBeing h where h.realHero = true and h.hasToothpick = false")
    List<HumanBeing> findRealHeroesWithoutToothpickForUpdate();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from HumanBeing h where h.realHero = true and h.car is null")
    List<HumanBeing> findRealHeroesWithoutCarForUpdate();
}
