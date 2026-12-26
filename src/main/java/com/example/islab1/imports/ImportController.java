package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/imports")
@RequiredArgsConstructor
public class ImportController {

    private final ImportService importService;
    private final ImportHistoryService importHistoryService;
    private final AuthService authService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> importFile(@RequestParam("file") MultipartFile file) {
        AppUser user = authService.requireCurrentUser();
        ImportResult result = importService.importFile(file, user);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> previewFile(@RequestParam("file") MultipartFile file) {
        authService.requireCurrentUser();
        ImportResult result = importService.previewFile(file);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> history(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        AppUser user = authService.requireCurrentUser();
        Page<ImportOperationDto> result = importHistoryService.list(user, page, size);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", result.getContent());
        body.put("totalPages", result.getTotalPages());
        body.put("totalElements", result.getTotalElements());
        body.put("currentPage", result.getNumber());
        body.put("pageSize", result.getSize());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{id}")
    public ImportOperationDto detail(@PathVariable Long id) {
        AppUser user = authService.requireCurrentUser();
        return importHistoryService.get(user, id);
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<byte[]> downloadFile(@PathVariable Long id) {
        AppUser user = authService.requireCurrentUser();
        ImportFilePayload payload = importHistoryService.loadFile(user, id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(payload.fileName(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .contentLength(payload.data().length)
                .body(payload.data());
    }
}
