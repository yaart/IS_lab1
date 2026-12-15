package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.AuthService;
import com.example.islab1.exception.ForbiddenException;
import com.example.islab1.exception.ResourceNotFoundException;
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
        ImportOperation operation = importOperationRepository.findDetailById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Операция импорта не найдена: " + id));
        if (!authService.isAdmin(user)
                && !operation.getUser().getId().equals(user.getId())) {
            throw new ForbiddenException("Доступ к чужой операции импорта запрещён");
        }
        return toDto(operation);
    }

    private ImportOperationDto toDto(ImportOperation operation) {
        List<ImportError> errors = parseErrors(operation.getErrorDetails());
        Integer totalErrors = operation.getTotalErrors();
        if (totalErrors == null) {
            totalErrors = errors.size();
        }
        Integer addedCount = operation.getStatus() == ImportStatus.SUCCESS
                ? operation.getAddedCount()
                : null;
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
                totalErrors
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
