package com.example.islab1.service;

import com.example.islab1.config.TxConfig;
import com.example.islab1.dto.request.HumanBeingRequest;
import com.example.islab1.entity.Car;
import com.example.islab1.entity.Coordinates;
import com.example.islab1.entity.HumanBeing;
import com.example.islab1.entity.WeaponType;
import com.example.islab1.exception.BusinessException;
import com.example.islab1.exception.ConflictException;
import com.example.islab1.exception.ResourceNotFoundException;
import com.example.islab1.repository.CarRepository;
import com.example.islab1.repository.CoordinatesRepository;
import com.example.islab1.repository.HumanBeingRepository;
import com.example.islab1.specification.HumanBeingSpecification;
import com.example.islab1.websocket.ChangeType;
import com.example.islab1.websocket.EntityChangePublisher;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.validation.annotation.Validated;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
@Validated
public class HumanBeingService {

    public static final String STALE_MESSAGE =
            "Объект был изменён или удалён другим пользователем. Обновите данные и повторите попытку.";

    private static final int CREATE_ATTEMPTS = 10;

    private final HumanBeingRepository repository;
    private final CoordinatesRepository coordinatesRepository;
    private final CarRepository carRepository;
    private final CoordinatesService coordinatesService;
    private final CarService carService;
    private final EntityChangePublisher publisher;
    private final TransactionTemplate criticalTransactionTemplate;

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public Page<HumanBeing> findAll(int page, int size, String sortBy, String sortDir,
                                     String filterName, String filterMood, String filterWeaponType,
                                     String filterCarName) {
        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Specification<HumanBeing> spec = Specification.where(null);
        if (filterName != null && !filterName.isBlank()) {
            spec = spec.and(HumanBeingSpecification.filterByName(filterName));
        }
        if (filterMood != null && !filterMood.isBlank()) {
            spec = spec.and(HumanBeingSpecification.filterByMood(filterMood));
        }
        if (filterWeaponType != null && !filterWeaponType.isBlank()) {
            spec = spec.and(HumanBeingSpecification.filterByWeaponType(filterWeaponType));
        }
        if (filterCarName != null && !filterCarName.isBlank()) {
            spec = spec.and(HumanBeingSpecification.filterByCarName(filterCarName));
        }
        return repository.findAll(spec, PageRequest.of(page, size, sort));
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public HumanBeing findById(Integer id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("HumanBeing not found: " + id));
    }

    /**
     * Uniqueness check and insert must be one SERIALIZABLE transaction
     * (isolation is configurable for the JMeter experiment).
     */
    public HumanBeing create(@Valid HumanBeingRequest request) {
        validateImpactSpeed(request);
        for (int attempt = 1; attempt <= CREATE_ATTEMPTS; attempt++) {
            try {
                HumanBeing saved = criticalTransactionTemplate.execute(status -> doCreate(request));
                return Objects.requireNonNull(saved);
            } catch (ConflictException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                if (TxConfig.isSerializationFailure(ex)) {
                    if (attempt < CREATE_ATTEMPTS) {
                        log.warn("Serialization failure during create (attempt {}/{}), retrying",
                                attempt, CREATE_ATTEMPTS);
                        backoff(attempt);
                        continue;
                    }
                    throw new ConflictException("SERIALIZATION_CONFLICT",
                            "Не удалось создать объект из-за параллельного изменения. Повторите попытку.");
                }
                throw ex;
            }
        }
        throw new ConflictException("SERIALIZATION_CONFLICT",
                "Не удалось создать объект из-за параллельного изменения. Повторите попытку.");
    }

    private HumanBeing doCreate(HumanBeingRequest request) {
        String canonicalName = NameNormalizer.canonical(request.getName());
        if (canonicalName == null) {
            throw new IllegalArgumentException("Имя не должно быть пустым");
        }
        String normalizedName = NameNormalizer.normalize(canonicalName);
        List<HumanBeing> duplicates = repository.findAllByNormalizedName(normalizedName);
        if (!duplicates.isEmpty()) {
            throw duplicateName(canonicalName, duplicates.get(0));
        }

        Coordinates coordinates = coordinatesService.resolve(request.getCoordinates());
        Car car = carService.resolve(request.getCar());

        HumanBeing human = HumanBeing.builder()
                .name(canonicalName)
                .coordinates(coordinates)
                .realHero(request.isRealHero())
                .hasToothpick(request.isHasToothpick())
                .car(car)
                .mood(request.getMood())
                .impactSpeed(request.getImpactSpeed())
                .weaponType(request.getWeaponType())
                .build();
        HumanBeing saved = repository.saveAndFlush(human);
        publisher.publish(saved.getId(), ChangeType.CREATED);
        return saved;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public HumanBeing update(Integer id, @Valid HumanBeingRequest request) {
        validateImpactSpeed(request);
        HumanBeing existing = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("HumanBeing not found: " + id));
        checkVersion(existing, request.getVersion());

        String canonicalName = NameNormalizer.canonical(request.getName());
        if (canonicalName == null) {
            throw new IllegalArgumentException("Имя не должно быть пустым");
        }
        String oldNormalized = NameNormalizer.normalize(existing.getName());
        String newNormalized = NameNormalizer.normalize(canonicalName);
        if (!Objects.equals(oldNormalized, newNormalized)) {
            List<HumanBeing> duplicates = repository.findAllByNormalizedName(newNormalized).stream()
                    .filter(h -> !h.getId().equals(id))
                    .toList();
            if (!duplicates.isEmpty()) {
                throw duplicateName(canonicalName, duplicates.get(0));
            }
        }

        // Resolve associated entities BEFORE mutating the managed HumanBeing:
        // the queries below trigger an auto-flush, which would bump @Version
        // once for the partially updated entity and once for the final update.
        Coordinates coordinates = coordinatesService.resolve(request.getCoordinates());
        Car car = carService.resolve(request.getCar());

        existing.setName(canonicalName);
        existing.setCoordinates(coordinates);
        existing.setRealHero(request.isRealHero());
        existing.setHasToothpick(request.isHasToothpick());
        existing.setCar(car);
        existing.setMood(request.getMood());
        existing.setImpactSpeed(request.getImpactSpeed());
        existing.setWeaponType(request.getWeaponType());
        HumanBeing saved = repository.saveAndFlush(existing);
        publisher.publish(saved.getId(), ChangeType.UPDATED);
        return saved;
    }

    /**
     * The referenced HumanBeing, Coordinates and Car rows are locked
     * pessimistically, so the "used by another object" check cannot race
     * with the actual delete.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Integer id, Long version) {
        HumanBeing human = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("HumanBeing not found: " + id));
        checkVersion(human, version);

        Long coordinatesId = human.getCoordinates().getId();
        coordinatesRepository.findByIdForUpdate(coordinatesId)
                .orElseThrow(() -> new ResourceNotFoundException("Coordinates not found: " + coordinatesId));
        List<HumanBeing> coordinatesUsers = repository.findByCoordinatesIdAndIdNot(coordinatesId, id);
        if (!coordinatesUsers.isEmpty()) {
            throw new BusinessException(
                    "Невозможно удалить объект #" + id + " (" + human.getName() + "): его координаты (ID: " + coordinatesId +
                    ") используются другими объектами: " + describe(coordinatesUsers) +
                    ". Удалите или измените их сначала.");
        }

        if (human.getCar() != null) {
            Long carId = human.getCar().getId();
            carRepository.findByIdForUpdate(carId)
                    .orElseThrow(() -> new ResourceNotFoundException("Car not found: " + carId));
            List<HumanBeing> carUsers = repository.findByCarIdAndIdNot(carId, id);
            if (!carUsers.isEmpty()) {
                throw new BusinessException(
                        "Невозможно удалить объект #" + id + " (" + human.getName() + "): его машина '" +
                        human.getCar().getName() + "' (ID: " + carId +
                        ") используется другими объектами: " + describe(carUsers) +
                        ". Удалите или измените их сначала.");
            }
        }

        repository.delete(human);
        repository.flush();
        publisher.publish(id, ChangeType.DELETED);
    }

    private void checkVersion(HumanBeing human, Long requestedVersion) {
        if (requestedVersion == null) {
            throw new ConflictException("STALE_OBJECT",
                    "Не передана версия объекта. Обновите данные и повторите попытку.");
        }
        if (!Objects.equals(human.getVersion(), requestedVersion)) {
            throw new ConflictException("STALE_OBJECT", STALE_MESSAGE);
        }
    }

    private void backoff(int attempt) {
        try {
            Thread.sleep(Math.min(10L * attempt, 150L));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private ConflictException duplicateName(String name, HumanBeing duplicate) {
        return new ConflictException("DUPLICATE_NAME",
                "Герой с именем \"" + name + "\" уже существует (#" + duplicate.getId() + ")");
    }

    private String describe(List<HumanBeing> humans) {
        return humans.stream()
                .map(h -> "#" + h.getId() + " (" + h.getName() + ")")
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
    }

    private void validateImpactSpeed(HumanBeingRequest request) {
        if (!Float.isFinite(request.getImpactSpeed())) {
            throw new IllegalArgumentException("Impact speed must be a finite number");
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public List<HumanBeing> findByImpactSpeed(float impactSpeed) {
        return repository.findByImpactSpeed(impactSpeed);
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public List<HumanBeing> findByWeaponTypeLessThan(WeaponType weaponType) {
        var types = Arrays.stream(WeaponType.values())
                .filter(w -> w.ordinal() < weaponType.ordinal())
                .toList();
        if (types.isEmpty()) return List.of();
        return repository.findByWeaponTypeIn(types);
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public List<HumanBeing> findByImpactSpeedGreaterThan(float impactSpeed) {
        return repository.findByImpactSpeedGreaterThan(impactSpeed);
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public List<HumanBeing> getRealHeroesWithoutToothpickList() {
        return repository.findRealHeroesWithoutToothpick();
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public List<HumanBeing> getHeroesWithoutCarList() {
        return repository.findByRealHeroTrueAndCarIsNull();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<HumanBeing> deleteRealHeroesWithoutToothpickList() {
        var heroes = repository.findRealHeroesWithoutToothpickForUpdate();
        repository.deleteAll(heroes);
        repository.flush();
        for (var h : heroes) {
            publisher.publish(h.getId(), ChangeType.DELETED, true);
        }
        if (!heroes.isEmpty()) {
            publisher.publishSpecialOperation("DELETE_WITHOUT_TOOTHPICK",
                    heroes.stream().map(HumanBeing::getId).toList());
        }
        return heroes;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<HumanBeing> transferHeroesToLadaKalinaList() {
        var lada = carService.getOrCreateLadaKalina();
        var heroes = repository.findRealHeroesWithoutCarForUpdate();
        for (var h : heroes) {
            h.setCar(lada);
        }
        repository.saveAll(heroes);
        repository.flush();
        for (var h : heroes) {
            publisher.publish(h.getId(), ChangeType.UPDATED, true);
        }
        if (!heroes.isEmpty()) {
            publisher.publishSpecialOperation("TRANSFER_TO_LADA",
                    heroes.stream().map(HumanBeing::getId).toList());
        }
        return heroes;
    }
}
