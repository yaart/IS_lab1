package com.example.islab1.imports;

import com.example.islab1.admin.FaultInjectionService;
import com.example.islab1.config.TxConfig;
import com.example.islab1.entity.Car;
import com.example.islab1.entity.Coordinates;
import com.example.islab1.entity.HumanBeing;
import com.example.islab1.repository.CarRepository;
import com.example.islab1.repository.CoordinatesRepository;
import com.example.islab1.repository.HumanBeingRepository;
import com.example.islab1.service.CarService;
import com.example.islab1.service.NameNormalizer;
import com.example.islab1.storage.ArchiveHandle;
import com.example.islab1.storage.FileArchiveService;
import com.example.islab1.storage.StorageJournalService;
import com.example.islab1.storage.StorageTransaction;
import com.example.islab1.storage.StorageTxState;
import com.example.islab1.storage.StorageUnavailableException;
import com.example.islab1.websocket.EntityChangePublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImportOrchestrator {

    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_SUMMARY = 1900;

    private final PlatformTransactionManager transactionManager;
    private final ImportOperationRepository operationRepository;
    private final ImportOperationService operationService;
    private final ImportConflictChecker conflictChecker;
    private final HumanBeingRepository humanBeingRepository;
    private final CoordinatesRepository coordinatesRepository;
    private final CarRepository carRepository;
    private final CarService carService;
    private final EntityChangePublisher publisher;
    private final FileArchiveService archive;
    private final StorageJournalService journal;
    private final FaultInjectionService faults;
    private final ObjectMapper objectMapper;

    @Value("${app.tx.critical-isolation:SERIALIZABLE}")
    private String criticalIsolationName;

    private int criticalIsolation;

    @PostConstruct
    void init() {
        this.criticalIsolation = TxConfig.parseIsolation(criticalIsolationName);
    }

    public ImportExecutionOutcome execute(ImportExecution execution) {
        if (execution.fileBytes() == null) {
            operationService.markFailed(execution.importId(), execution.errorSummary(),
                    execution.errorDetails(), execution.totalErrors(), StorageStatus.NONE);
            return new ImportExecutionOutcome(0, List.of(), 0, StorageStatus.NONE, null);
        }
        return executeTwoPhase(execution);
    }

    private ImportExecutionOutcome executeTwoPhase(ImportExecution execution) {
        String txnId = UUID.randomUUID().toString();
        String fileKey = archive.buildFileKey(execution.importId(), execution.fileName());
        ArchiveHandle handle = archive.stage(txnId, execution.fileName(), execution.fileBytes());

        journal.prepare(StorageTransaction.builder()
                .txnId(txnId)
                .importId(execution.importId())
                .fileKey(fileKey)
                .spoolKey(handle.spoolKey())
                .fileName(truncate(execution.fileName(), 255))
                .contentType(truncate(execution.contentType(), 128))
                .fileSize(handle.size())
                .checksum(handle.checksum())
                .state(StorageTxState.PREPARED)
                .build());

        DbOutcome dbOutcome;
        try {
            dbOutcome = prepareAndCommitDatabase(execution, txnId, fileKey, handle);
        } catch (RuntimeException ex) {
            compensate(execution, txnId, handle, fileKey, ex);
            throw ex;
        }
        return promoteStorage(execution, txnId, fileKey, handle, dbOutcome);
    }

    private DbOutcome prepareAndCommitDatabase(ImportExecution execution, String txnId,
                                               String fileKey, ArchiveHandle handle) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            DefaultTransactionDefinition definition = new DefaultTransactionDefinition();
            definition.setName("import-2pc");
            definition.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            definition.setIsolationLevel(criticalIsolation);
            TransactionStatus status = transactionManager.getTransaction(definition);
            try {
                if (faults.isDbFailure()) {
                    throw new DataAccessResourceFailureException("Fault injection: database failure");
                }

                ImportErrorCollector conflicts = new ImportErrorCollector();
                int added = 0;
                if (!execution.rows().isEmpty()) {
                    conflicts = conflictChecker.findExistingNameConflicts(execution.rows());
                    if (!conflicts.hasErrors()) {
                        added = insertRows(execution.importId(), execution.rows());
                    }
                }
                applyOutcome(execution, txnId, fileKey, handle, conflicts, added);

                if (faults.isAfterPrepareError()) {
                    throw new IllegalStateException("Fault injection: RuntimeException after prepare");
                }
                if (faults.isStoragePrepareFail()) {
                    throw new ImportAbortedException(
                            "Storage participant voted NO (fault injection: storage-prepare-fail)");
                }

                transactionManager.commit(status);
                return new DbOutcome(added, conflicts.errors(), conflicts.totalErrors());
            } catch (RuntimeException ex) {
                rollbackQuietly(status);
                if (TxConfig.isSerializationFailure(ex) && attempt < MAX_ATTEMPTS) {
                    log.warn("Serialization failure during import {} (attempt {}/{}), retrying",
                            execution.importId(), attempt, MAX_ATTEMPTS);
                    backoff(attempt);
                    continue;
                }
                throw ex;
            }
        }
        throw new ImportSerializationException("Import retries exhausted", null);
    }

    private void applyOutcome(ImportExecution execution, String txnId, String fileKey,
                              ArchiveHandle handle, ImportErrorCollector conflicts, int added) {
        ImportOperation operation = operationRepository.findById(execution.importId())
                .orElseThrow(() -> new IllegalStateException(
                        "Import operation disappeared: " + execution.importId()));

        boolean dataCommitted = !execution.rows().isEmpty() && !conflicts.hasErrors();
        if (dataCommitted) {
            operation.setStatus(ImportStatus.SUCCESS);
            operation.setAddedCount(added);
            operation.setErrorMessage(null);
            operation.setErrorDetails(null);
            operation.setTotalErrors(0);
        } else {
            operation.setStatus(ImportStatus.FAILED);
            operation.setAddedCount(null);
            if (conflicts.hasErrors()) {
                operation.setErrorMessage(summary("Конфликт уникальности",
                        conflicts.errors(), conflicts.totalErrors()));
                operation.setErrorDetails(serializeErrors(conflicts.errors()));
                operation.setTotalErrors(conflicts.totalErrors());
            } else {
                operation.setErrorMessage(truncate(execution.errorSummary(), MAX_SUMMARY));
                operation.setErrorDetails(execution.errorDetails());
                operation.setTotalErrors(execution.totalErrors());
            }
        }
        operation.setFinishedAt(LocalDateTime.now());
        operation.setTxnId(txnId);
        operation.setFileKey(fileKey);
        operation.setSpoolKey(handle == null ? null : handle.spoolKey());
        operation.setChecksum(handle == null ? null : handle.checksum());
        operation.setFileSize(handle == null ? null : handle.size());
        operation.setStorageStatus(StorageStatus.PENDING);
        operationRepository.save(operation);
        operationRepository.flush();
    }

    private ImportExecutionOutcome promoteStorage(ImportExecution execution, String txnId,
                                                  String fileKey, ArchiveHandle handle, DbOutcome db) {
        try {
            archive.promote(handle, fileKey, execution.contentType());
            operationService.markStorageStored(execution.importId(), fileKey);
            journal.setState(txnId, StorageTxState.COMMITTED, null);
            return new ImportExecutionOutcome(db.added(), db.conflictErrors(),
                    db.totalConflictErrors(), StorageStatus.STORED, fileKey);
        } catch (StorageUnavailableException ex) {
            log.warn("Import {} committed data, but file promotion is deferred: {}",
                    execution.importId(), ex.getMessage());
            operationService.markStoragePending(execution.importId(), handle.spoolKey(),
                    handle.checksum(), handle.size(), ex.getMessage());
            journal.setState(txnId, StorageTxState.PENDING_STORAGE, ex.getMessage());
            return new ImportExecutionOutcome(db.added(), db.conflictErrors(),
                    db.totalConflictErrors(), StorageStatus.PENDING, fileKey);
        }
    }

    private void compensate(ImportExecution execution, String txnId, ArchiveHandle handle,
                            String fileKey, RuntimeException cause) {
        archive.abort(handle, fileKey);
        journal.setState(txnId, StorageTxState.ABORTED, cause.getMessage());
        try {
            operationService.markFailed(execution.importId(), cause.getMessage(), null, null,
                    StorageStatus.ABORTED);
        } catch (RuntimeException ex) {
            log.error("Failed to record aborted import {}: {}", execution.importId(), ex.getMessage());
        }
    }

    private int insertRows(Long importId, List<ParsedHuman> rows) {
        Map<String, String> carNames = new LinkedHashMap<>();
        for (ParsedHuman row : rows) {
            if (row.carName() != null) {
                carNames.putIfAbsent(NameNormalizer.normalize(row.carName()), row.carName());
            }
        }
        Map<String, Car> carsByNormalizedName = resolveCars(carNames);

        List<Coordinates> coordinates = new ArrayList<>(rows.size());
        for (ParsedHuman row : rows) {
            coordinates.add(Coordinates.builder().x(row.x()).y(row.y()).build());
        }
        coordinatesRepository.saveAll(coordinates);

        List<HumanBeing> humans = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            ParsedHuman row = rows.get(i);
            Car car = row.carName() == null
                    ? null
                    : carsByNormalizedName.get(NameNormalizer.normalize(row.carName()));
            humans.add(HumanBeing.builder()
                    .name(row.name())
                    .coordinates(coordinates.get(i))
                    .realHero(row.realHero())
                    .hasToothpick(row.hasToothpick())
                    .car(car)
                    .mood(row.mood())
                    .impactSpeed(row.impactSpeed())
                    .weaponType(row.weaponType())
                    .build());
        }
        humanBeingRepository.saveAll(humans);
        humanBeingRepository.flush();

        int added = humans.size();
        publisher.publishBulkImport(importId, added);
        return added;
    }

    private Map<String, Car> resolveCars(Map<String, String> carNames) {
        Map<String, Car> result = new HashMap<>();
        if (carNames.isEmpty()) {
            return result;
        }

        carService.lockNames(carNames.keySet());
        List<Car> existing = carRepository.findAllByNormalizedNameIn(carNames.keySet());
        Map<String, List<Car>> grouped = new HashMap<>();
        for (Car car : existing) {
            String normalized = NameNormalizer.normalize(car.getName());
            if (normalized != null) {
                grouped.computeIfAbsent(normalized, key -> new ArrayList<>()).add(car);
            }
        }
        for (Map.Entry<String, List<Car>> entry : grouped.entrySet()) {
            List<Car> cars = entry.getValue();
            Car chosen = cars.stream().min((a, b) -> Long.compare(a.getId(), b.getId())).orElseThrow();
            if (cars.size() > 1) {
                log.warn("Legacy duplicate cars with normalized name '{}': {}; using #{}",
                        entry.getKey(), cars.stream().map(Car::getId).toList(), chosen.getId());
            }
            result.put(entry.getKey(), chosen);
        }

        List<Car> toCreate = new ArrayList<>();
        for (Map.Entry<String, String> entry : carNames.entrySet()) {
            if (!result.containsKey(entry.getKey())) {
                toCreate.add(Car.builder().name(entry.getValue()).build());
            }
        }
        if (!toCreate.isEmpty()) {
            List<Car> saved = carRepository.saveAll(toCreate);
            for (Car car : saved) {
                result.put(NameNormalizer.normalize(car.getName()), car);
            }
        }
        return result;
    }

    private void rollbackQuietly(TransactionStatus status) {
        try {
            transactionManager.rollback(status);
        } catch (RuntimeException ex) {
            log.warn("Rollback of import transaction failed: {}", ex.getMessage());
        }
    }

    private void backoff(int attempt) {
        try {
            Thread.sleep(Math.min(10L * attempt, 150L));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private String summary(String prefix, List<ImportError> errors, int totalErrors) {
        StringBuilder summary = new StringBuilder(prefix).append(": ").append(totalErrors);
        if (totalErrors > errors.size()) {
            summary.append(" (показаны первые ").append(errors.size()).append(")");
        }
        if (!errors.isEmpty()) {
            summary.append(". Первая ошибка: ").append(errors.get(0).message());
        }
        return truncate(summary.toString(), MAX_SUMMARY);
    }

    private String serializeErrors(List<ImportError> errors) {
        try {
            return objectMapper.writeValueAsString(errors);
        } catch (Exception ex) {
            log.warn("Failed to serialize import errors: {}", ex.getMessage());
            return "[]";
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private record DbOutcome(int added, List<ImportError> conflictErrors, int totalConflictErrors) {
    }
}
