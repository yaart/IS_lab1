package com.example.islab1.imports;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.AuthService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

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
    public ResponseEntity<?> importFile(@RequestParam("file") MultipartFile file, HttpSession session) {
        AppUser user = authService.requireCurrentUser(session);
        ImportResult result = importService.importFile(file, user);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> previewFile(@RequestParam("file") MultipartFile file, HttpSession session) {
        authService.requireCurrentUser(session);
        ImportResult result = importService.previewFile(file);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> history(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpSession session) {
        AppUser user = authService.requireCurrentUser(session);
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
    public ImportOperationDto detail(@PathVariable Long id, HttpSession session) {
        AppUser user = authService.requireCurrentUser(session);
        return importHistoryService.get(user, id);
    }
}
