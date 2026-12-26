package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.example.islab1.exception.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImportService {

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private static final int PREVIEW_ROWS_LIMIT = 50;

    private final ImportOperationService importOperationService;
    private final ImportParser importParser;
    private final ImportConflictChecker conflictChecker;
    private final ImportOrchestrator orchestrator;
    private final ObjectMapper objectMapper;

    public ImportResult importFile(MultipartFile file, AppUser user) {
        if (file == null) {
            return new ImportResult(HttpStatus.BAD_REQUEST,
                    new ApiErrorResponse(400, "Не выбран файл для импорта"));
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            return new ImportResult(HttpStatus.PAYLOAD_TOO_LARGE,
                    new ApiErrorResponse(413, "Файл превышает допустимый размер 10 МБ", "PAYLOAD_TOO_LARGE"));
        }
        if (!isJsonContentType(file.getContentType())) {
            return new ImportResult(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    new ApiErrorResponse(415,
                            "Файл должен быть JSON (Content-Type: application/json, UTF-8)",
                            "UNSUPPORTED_MEDIA_TYPE"));
        }

        ImportOperation operation = importOperationService.start(user, safeFileName(file.getOriginalFilename()));
        Long importId = operation.getId();
        String fileName = safeFileName(file.getOriginalFilename());
        String contentType = file.getContentType();

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            log.warn("Failed to read uploaded file for import {}: {}", importId, ex.getMessage());
            return recordFailure(importId, HttpStatus.BAD_REQUEST, "Не удалось прочитать файл",
                    List.of(new ImportError(0, "file", "Не удалось прочитать файл")), 1,
                    null, fileName, contentType);
        }
        if (bytes.length == 0) {
            return recordFailure(importId, HttpStatus.BAD_REQUEST, "Файл пуст",
                    List.of(new ImportError(0, "file", "Файл пуст")), 1, bytes, fileName, contentType);
        }

        String json;
        try {
            json = decodeUtf8(bytes);
        } catch (CharacterCodingException ex) {
            return recordFailure(importId, HttpStatus.BAD_REQUEST, "Файл должен быть в кодировке UTF-8",
                    List.of(new ImportError(0, "file", "Некорректная кодировка: ожидается UTF-8")), 1,
                    bytes, fileName, contentType);
        }
        if (json.startsWith("\uFEFF")) {
            json = json.substring(1);
        }

        ImportParser.ParseResult parsed;
        try {
            parsed = importParser.parse(json);
        } catch (RuntimeException ex) {
            log.error("Unexpected import parsing error for import {}", importId, ex);
            return recordFailure(importId, HttpStatus.BAD_REQUEST, "Не удалось обработать JSON-файл",
                    List.of(new ImportError(0, "file", "Не удалось обработать JSON-файл")), 1,
                    bytes, fileName, contentType);
        }

        if (parsed.errors().hasErrors()) {
            String summary = summary("Ошибки валидации", parsed.errors());
            return recordFailure(importId, HttpStatus.BAD_REQUEST, summary,
                    parsed.errors().errors(), parsed.errors().totalErrors(),
                    bytes, fileName, contentType);
        }

        try {
            ImportExecution execution = new ImportExecution(
                    importId, parsed.rows(), null, null, 0, bytes, fileName, contentType);
            ImportExecutionOutcome outcome = orchestrator.execute(execution);

            if (outcome.hasConflicts()) {
                String summary = summary("Конфликт уникальности",
                        outcome.conflictErrors(), outcome.totalConflictErrors());
                return new ImportResult(HttpStatus.CONFLICT,
                        new ImportFailureResponse(importId, "FAILED", summary,
                                outcome.conflictErrors(), outcome.totalConflictErrors()));
            }
            boolean deferred = outcome.storageStatus() == StorageStatus.PENDING;
            String status = deferred ? "PENDING_STORAGE" : "SUCCESS";
            return new ImportResult(HttpStatus.OK,
                    new ImportSuccessResponse(importId, status, outcome.addedCount(),
                            outcome.storageStatus(), List.of()));
        } catch (ImportSerializationException ex) {
            log.warn("Import {} aborted after serialization retries: {}", importId, ex.getMessage());
            return abortResponse(importId, HttpStatus.CONFLICT,
                    "Конфликт параллельного импорта (serialization failure). Повторите попытку.",
                    List.of(), 0);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Import {} failed due to data integrity violation: {}", importId, ex.getMessage());
            return abortResponse(importId, HttpStatus.BAD_REQUEST,
                    "Нарушено ограничение базы данных; импорт отменён",
                    List.of(new ImportError(0, "database", "Нарушено ограничение базы данных")), 1);
        } catch (RuntimeException ex) {
            log.error("Import {} failed unexpectedly", importId, ex);
            return abortResponse(importId, HttpStatus.INTERNAL_SERVER_ERROR,
                    "Внутренняя ошибка импорта; изменения отменены",
                    List.of(new ImportError(0, "file", "Внутренняя ошибка импорта")), 1);
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public ImportResult previewFile(MultipartFile file) {
        if (file == null) {
            return new ImportResult(HttpStatus.BAD_REQUEST,
                    new ApiErrorResponse(400, "Не выбран файл для импорта"));
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            return new ImportResult(HttpStatus.PAYLOAD_TOO_LARGE,
                    new ApiErrorResponse(413, "Файл превышает допустимый размер 10 МБ", "PAYLOAD_TOO_LARGE"));
        }
        if (!isJsonContentType(file.getContentType())) {
            return new ImportResult(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    new ApiErrorResponse(415,
                            "Файл должен быть JSON (Content-Type: application/json, UTF-8)",
                            "UNSUPPORTED_MEDIA_TYPE"));
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            return previewFailure("Не удалось прочитать файл",
                    new ImportError(0, "file", "Не удалось прочитать файл"));
        }
        if (bytes.length == 0) {
            return previewFailure("Файл пуст",
                    new ImportError(0, "file", "Файл пуст"));
        }

        String json;
        try {
            json = decodeUtf8(bytes);
        } catch (CharacterCodingException ex) {
            return previewFailure("Файл должен быть в кодировке UTF-8",
                    new ImportError(0, "file", "Некорректная кодировка: ожидается UTF-8"));
        }
        if (json.startsWith("\uFEFF")) {
            json = json.substring(1);
        }

        ImportParser.ParseResult parsed;
        try {
            parsed = importParser.parse(json);
        } catch (RuntimeException ex) {
            log.error("Unexpected preview parsing error", ex);
            return previewFailure("Не удалось обработать JSON-файл",
                    new ImportError(0, "file", "Не удалось обработать JSON-файл"));
        }

        int totalRows = parsed.totalRows();
        int validRows = parsed.rows().size();
        List<ImportPreviewRow> previewRows = parsed.rows().stream()
                .limit(PREVIEW_ROWS_LIMIT)
                .map(this::toPreviewRow)
                .toList();

        if (parsed.errors().hasErrors()) {
            return new ImportResult(HttpStatus.OK, new ImportPreviewResponse(
                    false, totalRows, validRows, 0, previewRows,
                    parsed.errors().errors(), parsed.errors().totalErrors(),
                    summary("Ошибки валидации", parsed.errors())));
        }

        ImportErrorCollector conflicts = conflictChecker.findExistingNameConflicts(parsed.rows());
        if (conflicts.hasErrors()) {
            return new ImportResult(HttpStatus.OK, new ImportPreviewResponse(
                    false, totalRows, validRows, 0, previewRows,
                    conflicts.errors(), conflicts.totalErrors(),
                    summary("Конфликт уникальности", conflicts)));
        }

        return new ImportResult(HttpStatus.OK, new ImportPreviewResponse(
                true, totalRows, validRows, validRows, previewRows,
                List.of(), 0, "Проверка пройдена"));
    }

    private ImportResult previewFailure(String message, ImportError error) {
        return new ImportResult(HttpStatus.OK, new ImportPreviewResponse(
                false, 0, 0, 0, List.of(), List.of(error), 1, message));
    }

    private ImportPreviewRow toPreviewRow(ParsedHuman row) {
        return new ImportPreviewRow(row.row(), row.name(), row.x(), row.y(),
                row.realHero(), row.hasToothpick(), row.carName(), row.mood(),
                row.impactSpeed(), row.weaponType());
    }

    private ImportResult recordFailure(Long importId, HttpStatus status, String summary,
                                       List<ImportError> errors, int totalErrors,
                                       byte[] bytes, String fileName, String contentType) {
        String details = serializeErrors(errors);
        boolean recorded = false;
        if (bytes != null && bytes.length > 0) {
            try {
                orchestrator.execute(new ImportExecution(
                        importId, List.of(), summary, details, totalErrors,
                        bytes, fileName, contentType));
                recorded = true;
            } catch (RuntimeException ex) {
                log.warn("2PC failure path for import {} fell back to plain FAILED status: {}",
                        importId, ex.getMessage());
            }
        }
        if (!recorded) {
            try {
                importOperationService.markFailed(importId, summary, details, totalErrors);
            } catch (RuntimeException ex) {
                log.error("Failed to persist FAILED status for import {}", importId, ex);
            }
        }
        return new ImportResult(status,
                new ImportFailureResponse(importId, "FAILED", summary, errors, totalErrors));
    }

    private ImportResult abortResponse(Long importId, HttpStatus status, String summary,
                                       List<ImportError> errors, int totalErrors) {
        try {
            importOperationService.markFailed(importId, summary, serializeErrors(errors), totalErrors,
                    StorageStatus.ABORTED);
        } catch (RuntimeException ex) {
            log.error("Failed to persist aborted import {}: {}", importId, ex.getMessage());
        }
        return new ImportResult(status,
                new ImportFailureResponse(importId, "FAILED", summary, errors, totalErrors));
    }

    private String serializeErrors(List<ImportError> errors) {
        try {
            return objectMapper.writeValueAsString(errors);
        } catch (Exception ex) {
            log.warn("Failed to serialize import errors: {}", ex.getMessage());
            return "[]";
        }
    }

    private String summary(String prefix, ImportErrorCollector collector) {
        return summary(prefix, collector.errors(), collector.totalErrors());
    }

    private String summary(String prefix, List<ImportError> errors, int totalErrors) {
        StringBuilder summary = new StringBuilder(prefix)
                .append(": ").append(totalErrors);
        if (totalErrors > errors.size()) {
            summary.append(" (показаны первые ").append(errors.size()).append(")");
        }
        if (!errors.isEmpty()) {
            summary.append(". Первая ошибка: ").append(errors.get(0).message());
        }
        return truncate(summary.toString(), 1900);
    }

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private String decodeUtf8(byte[] bytes) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
    }

    private boolean isJsonContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return false;
        }
        try {
            MediaType mediaType = MediaType.parseMediaType(contentType);
            if (!"application".equalsIgnoreCase(mediaType.getType())) {
                return false;
            }
            String subtype = mediaType.getSubtype().toLowerCase(Locale.ROOT);
            if (!"json".equals(subtype) && !subtype.endsWith("+json")) {
                return false;
            }
            var charset = mediaType.getCharset();
            return charset == null || "utf-8".equalsIgnoreCase(charset.name());
        } catch (Exception ex) {
            return false;
        }
    }

    private String safeFileName(String original) {
        if (original == null || original.isBlank()) {
            return "import.json";
        }
        String name = original.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.isBlank()) {
            name = "import.json";
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }
}
