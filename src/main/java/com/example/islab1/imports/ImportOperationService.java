package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.AppUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImportOperationService {

    private final ImportOperationRepository importOperationRepository;
    private final AppUserRepository appUserRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ImportOperation start(AppUser user, String fileName) {
        AppUser managedUser = appUserRepository.getReferenceById(user.getId());
        ImportOperation operation = ImportOperation.builder()
                .status(ImportStatus.IN_PROGRESS)
                .user(managedUser)
                .createdAt(LocalDateTime.now())
                .fileName(truncate(fileName, 255))
                .storageStatus(StorageStatus.NONE)
                .build();
        return importOperationRepository.saveAndFlush(operation);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(Long importId, String summary, String errorDetails, Integer totalErrors) {
        markFailed(importId, summary, errorDetails, totalErrors, StorageStatus.NONE);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(Long importId, String summary, String errorDetails, Integer totalErrors,
                           StorageStatus storageStatus) {
        importOperationRepository.findById(importId).ifPresent(operation -> {
            operation.setStatus(ImportStatus.FAILED);
            operation.setAddedCount(null);
            operation.setFinishedAt(LocalDateTime.now());
            operation.setErrorMessage(truncate(summary, 1900));
            operation.setErrorDetails(errorDetails);
            operation.setTotalErrors(totalErrors);
            if (storageStatus != null) {
                operation.setStorageStatus(storageStatus);
            }
            importOperationRepository.save(operation);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markStoragePending(Long importId, String spoolKey, String checksum,
                                   Long fileSize, String errorMessage) {
        importOperationRepository.findById(importId).ifPresent(operation -> {
            operation.setStorageStatus(StorageStatus.PENDING);
            operation.setSpoolKey(spoolKey);
            operation.setChecksum(checksum);
            operation.setFileSize(fileSize);
            operation.setErrorMessage(truncate(errorMessage, 1900));
            if (operation.getStatus() == ImportStatus.SUCCESS) {
                operation.setStatus(ImportStatus.PENDING_STORAGE);
            }
            importOperationRepository.save(operation);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markStorageStored(Long importId, String fileKey) {
        importOperationRepository.findById(importId).ifPresent(operation -> {
            operation.setStorageStatus(StorageStatus.STORED);
            operation.setFileKey(fileKey);
            operation.setSpoolKey(null);
            if (operation.getStatus() == ImportStatus.PENDING_STORAGE) {
                operation.setStatus(ImportStatus.SUCCESS);
            }
            importOperationRepository.save(operation);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markStorageAborted(Long importId, String summary, String errorDetails, Integer totalErrors) {
        markFailed(importId, summary, errorDetails, totalErrors, StorageStatus.ABORTED);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
