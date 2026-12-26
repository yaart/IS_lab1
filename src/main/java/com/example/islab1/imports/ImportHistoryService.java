package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.AuthService;
import com.example.islab1.exception.ForbiddenException;
import com.example.islab1.exception.ResourceNotFoundException;
import com.example.islab1.storage.FileArchiveService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImportHistoryService {

    private final ImportOperationRepository importOperationRepository;
    private final AuthService authService;
    private final ObjectMapper objectMapper;
    private final FileArchiveService archive;

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public Page<ImportOperationDto> list(AppUser user, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize,
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<ImportOperation> operations = authService.isAdmin(user)
                ? importOperationRepository.findAllWithUser(pageable)
                : importOperationRepository.findForUser(user.getId(), pageable);
        return operations.map(this::toDto);
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public ImportOperationDto get(AppUser user, Long id) {
        return toDto(loadAuthorized(user, id));
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public ImportFilePayload loadFile(AppUser user, Long id) {
        ImportOperation operation = loadAuthorized(user, id);
        String fileName = operation.getFileName() == null ? "import.json" : operation.getFileName();
        StorageStatus storageStatus = operation.getStorageStatus();
        if (storageStatus == StorageStatus.STORED) {
            return new ImportFilePayload(fileName, "application/json",
                    archive.readStored(operation.getFileKey()));
        }
        if (storageStatus == StorageStatus.PENDING) {
            if (archive.spoolExists(operation.getSpoolKey())) {
                return new ImportFilePayload(fileName, "application/json",
                        archive.readSpool(operation.getSpoolKey()));
            }
            if (operation.getFileKey() != null) {
                return new ImportFilePayload(fileName, "application/json",
                        archive.readStored(operation.getFileKey()));
            }
        }
        throw new ResourceNotFoundException("Файл для операции импорта недоступен: " + id);
    }

    private ImportOperation loadAuthorized(AppUser user, Long id) {
        ImportOperation operation = importOperationRepository.findDetailById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Операция импорта не найдена: " + id));
        if (!authService.isAdmin(user)
                && !operation.getUser().getId().equals(user.getId())) {
            throw new ForbiddenException("Доступ к чужой операции импорта запрещён");
        }
        return operation;
    }

    private ImportOperationDto toDto(ImportOperation operation) {
        List<ImportError> errors = parseErrors(operation.getErrorDetails());
        Integer totalErrors = operation.getTotalErrors();
        if (totalErrors == null) {
            totalErrors = errors.size();
        }
        boolean dataCommitted = operation.getStatus() == ImportStatus.SUCCESS
                || operation.getStatus() == ImportStatus.PENDING_STORAGE;
        Integer addedCount = dataCommitted ? operation.getAddedCount() : null;
        StorageStatus storageStatus = operation.getStorageStatus() == null
                ? StorageStatus.NONE
                : operation.getStorageStatus();
        boolean fileAvailable = operation.getFileName() != null
                && (storageStatus == StorageStatus.STORED || storageStatus == StorageStatus.PENDING);
        return new ImportOperationDto(
                operation.getId(),
                operation.getStatus(),
                operation.getUser().getUsername(),
                addedCount,
                operation.getCreatedAt(),
                operation.getFinishedAt(),
                operation.getFileName(),
                operation.getErrorMessage(),
                errors,
                totalErrors,
                storageStatus,
                operation.getFileSize(),
                fileAvailable
        );
    }

    private List<ImportError> parseErrors(String errorDetails) {
        if (errorDetails == null || errorDetails.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(errorDetails, new TypeReference<>() {
            });
        } catch (Exception ex) {
            log.warn("Failed to parse import error details: {}", ex.getMessage());
            return List.of();
        }
    }
}
