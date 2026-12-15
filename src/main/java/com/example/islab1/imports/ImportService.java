package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.example.islab1.config.TxConfig;
import com.example.islab1.entity.Car;
import com.example.islab1.entity.Coordinates;
import com.example.islab1.entity.HumanBeing;
import com.example.islab1.exception.ApiErrorResponse;
import com.example.islab1.repository.CarRepository;
import com.example.islab1.repository.CoordinatesRepository;
import com.example.islab1.repository.HumanBeingRepository;
import com.example.islab1.service.NameNormalizer;
import com.example.islab1.websocket.EntityChangePublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImportService {

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private static final int MAX_ATTEMPTS = 5;
    private static final int PREVIEW_ROWS_LIMIT = 50;

    private final ImportOperationService importOperationService;
    private final ImportOperationRepository importOperationRepository;
    private final ImportParser importParser;
    private final HumanBeingRepository humanBeingRepository;
    private final CoordinatesRepository coordinatesRepository;
    private final CarRepository carRepository;
    private final com.example.islab1.service.CarService carService;
    private final TransactionTemplate criticalTransactionTemplate;
    private final EntityChangePublisher publisher;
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

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            log.warn("Failed to read uploaded file for import {}: {}", importId, ex.getMessage());
            return fail(importId, HttpStatus.BAD_REQUEST, "Не удалось прочитать файл",
                    List.of(new ImportError(0, "file", "Не удалось прочитать файл")), 1);
        }
        if (bytes.length == 0) {
            return fail(importId, HttpStatus.BAD_REQUEST, "Файл пуст",
                    List.of(new ImportError(0, "file", "Файл пуст")), 1);
        }

        String json;
        try {
            json = decodeUtf8(bytes);
        } catch (CharacterCodingException ex) {
            return fail(importId, HttpStatus.BAD_REQUEST, "Файл должен быть в кодировке UTF-8",
                    List.of(new ImportError(0, "file", "Некорректная кодировка: ожидается UTF-8")), 1);
        }
        if (json.startsWith("\uFEFF")) {
            json = json.substring(1);
        }

        ImportParser.ParseResult parsed;
        try {
            parsed = importParser.parse(json);
        } catch (RuntimeException ex) {
            log.error("Unexpected import parsing error for import {}", importId, ex);
            return fail(importId, HttpStatus.BAD_REQUEST, "Не удалось обработать JSON-файл",
                    List.of(new ImportError(0, "file", "Не удалось обработать JSON-файл")), 1);
        }

        if (parsed.errors().hasErrors()) {
            String summary = summary("Ошибки валидации", parsed.errors());
            return fail(importId, HttpStatus.BAD_REQUEST, summary,
                    parsed.errors().errors(), parsed.errors().totalErrors());
        }

        try {
            int added = executeCriticalImport(importId, parsed.rows());
            return new ImportResult(HttpStatus.OK,
                    new ImportSuccessResponse(importId, "SUCCESS", added, List.of()));
        } catch (ImportConflictException ex) {
            String summary = summary("Конфликт уникальности", ex.getErrors(), ex.getTotalErrors());
            return fail(importId, HttpStatus.CONFLICT, summary, ex.getErrors(), ex.getTotalErrors());
        } catch (ImportSerializationException ex) {
            log.warn("Import {} aborted after serialization retries: {}", importId, ex.getMessage());
            return fail(importId, HttpStatus.CONFLICT,
                    "Конфликт параллельного импорта (serialization failure). Повторите попытку.",
                    List.of(), 0);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Import {} failed due to data integrity violation: {}", importId, ex.getMessage());
            return fail(importId, HttpStatus.BAD_REQUEST,
                    "Нарушено ограничение базы данных; импорт отменён",
                    List.of(new ImportError(0, "database", "Нарушено ограничение базы данных")), 1);
        } catch (RuntimeException ex) {
            log.error("Import {} failed unexpectedly", importId, ex);
            return fail(importId, HttpStatus.INTERNAL_SERVER_ERROR,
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

        ImportErrorCollector conflicts = findExistingNameConflicts(parsed.rows());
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

    private int executeCriticalImport(Long importId, List<ParsedHuman> rows) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                Integer added = criticalTransactionTemplate.execute(status -> doImportInTransaction(importId, rows));
                return added == null ? 0 : added;
            } catch (ImportConflictException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                if (TxConfig.isSerializationFailure(ex)) {
                    if (attempt < MAX_ATTEMPTS) {
                        log.warn("Serialization failure during import {} (attempt {}/{}), retrying",
                                importId, attempt, MAX_ATTEMPTS);
                        try {
                            Thread.sleep(Math.min(10L * attempt, 150L));
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                        continue;
                    }
                    throw new ImportSerializationException(
                            "Serialization failure after " + MAX_ATTEMPTS + " attempts", ex);
                }
                throw ex;
            }
        }
        throw new ImportSerializationException("Import retries exhausted", null);
    }

    private ImportErrorCollector findExistingNameConflicts(List<ParsedHuman> rows) {
        List<String> normalizedNames = rows.stream()
                .map(row -> NameNormalizer.normalize(row.name()))
                .distinct()
                .toList();

        List<HumanBeing> existing = humanBeingRepository.findAllByNormalizedNameIn(normalizedNames);
        Map<String, HumanBeing> existingByName = new HashMap<>();
        for (HumanBeing human : existing) {
            String normalized = NameNormalizer.normalize(human.getName());
            if (normalized == null) {
                continue;
            }
            existingByName.merge(normalized, human,
                    (first, second) -> first.getId() <= second.getId() ? first : second);
        }

        ImportErrorCollector conflicts = new ImportErrorCollector();
        for (ParsedHuman row : rows) {
            String normalized = NameNormalizer.normalize(row.name());
            HumanBeing duplicate = normalized == null ? null : existingByName.get(normalized);
            if (duplicate != null) {
                conflicts.add(row.row(), "name",
                        "Герой с именем \"" + row.name() + "\" уже существует (#" + duplicate.getId() + ")");
            }
        }
        return conflicts;
    }

    private int doImportInTransaction(Long importId, List<ParsedHuman> rows) {
        ImportErrorCollector conflicts = findExistingNameConflicts(rows);
        if (conflicts.hasErrors()) {
            throw new ImportConflictException("Duplicate human names in database",
                    conflicts.errors(), conflicts.totalErrors());
        }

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
            Car car = row.carName() == null ? null : carsByNormalizedName.get(NameNormalizer.normalize(row.carName()));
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
        ImportOperation operation = importOperationRepository.findById(importId)
                .orElseThrow(() -> new IllegalStateException("Import operation disappeared: " + importId));
        operation.setStatus(ImportStatus.SUCCESS);
        operation.setAddedCount(added);
        operation.setFinishedAt(LocalDateTime.now());
        operation.setErrorMessage(null);
        operation.setErrorDetails(null);
        operation.setTotalErrors(0);
        importOperationRepository.save(operation);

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

    private ImportResult fail(Long importId, HttpStatus status, String summary,
                              List<ImportError> errors, int totalErrors) {
        try {
            importOperationService.markFailed(importId, summary, serializeErrors(errors), totalErrors);
        } catch (RuntimeException ex) {
            log.error("Failed to persist FAILED status for import {}", importId, ex);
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
