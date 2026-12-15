package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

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
                .build();
        return importOperationRepository.saveAndFlush(operation);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(Long importId, String summary, String errorDetails, Integer totalErrors) {
        importOperationRepository.findById(importId).ifPresent(operation -> {
            operation.setStatus(ImportStatus.FAILED);
            operation.setAddedCount(null);
            operation.setFinishedAt(LocalDateTime.now());
            operation.setErrorMessage(truncate(summary, 1900));
            operation.setErrorDetails(errorDetails);
            operation.setTotalErrors(totalErrors);
            importOperationRepository.save(operation);
        });
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
