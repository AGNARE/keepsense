package com.keepsense.imports.api;

import com.keepsense.imports.domain.ImportEntity;
import com.keepsense.imports.service.ImportSchema;
import com.keepsense.imports.service.ImportService;
import com.keepsense.shared.web.PageResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Импорт CSV (раздел 8.7 ТЗ): шаблоны, пробный прогон, применение, история и отчёт об ошибках.
 *
 * <p>Права: {@code import.run} на весь контроллер и право записи сущности внутри сервиса
 * (FR-IMP-6, раздел 3.2). Никакого экспорта доменных данных здесь нет — только шаблоны и отчёт об ошибках (ТЗ 1.7).
 */
@RestController
@RequestMapping("/api/v1/imports")
@PreAuthorize("hasAuthority('import.run')")
public class ImportController {

    private static final MediaType CSV = MediaType.parseMediaType("text/csv; charset=utf-8");

    private final ImportService importService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    public ImportController(
            ImportService importService, com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this.importService = importService;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/templates/{entity}")
    public ResponseEntity<byte[]> template(@PathVariable String entity) {
        ImportEntity type = ImportEntity.fromCode(entity);
        byte[] body = (ImportSchema.BOM + importService.template(type)).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + type.code() + "-template.csv\"")
                .body(body);
    }

    @PostMapping(value = "/{entity}/dry-run", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportDryRunDto dryRun(@PathVariable String entity, @RequestPart("file") MultipartFile file) {
        return importService.dryRun(ImportEntity.fromCode(entity), file);
    }

    /**
     * Применение импорта: 202 и карточка задачи. В теле одновременно {@code jobId} (контракт раздела 8.7)
     * и полная карточка с {@code id} — интерфейсу нужен {@code id}, чтобы открыть прогресс по ссылке.
     */
    @PostMapping(value = "/{entity}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> start(
            @PathVariable String entity,
            @RequestPart("file") MultipartFile file,
            @RequestParam(name = "failFast", required = false, defaultValue = "false") boolean failFast) {
        ImportJobDto job = importService.start(ImportEntity.fromCode(entity), file, failFast);
        Map<String, Object> body = new java.util.LinkedHashMap<>(
                objectMapper.convertValue(job, new com.fasterxml.jackson.core.type.TypeReference<>() {}));
        body.put("jobId", job.id());
        return ResponseEntity.accepted().body(body);
    }

    @GetMapping
    public PageResponse<ImportJobDto> list(
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size) {
        return importService.list(page, size);
    }

    @GetMapping("/{id}")
    public ImportJobDto.Detail get(@PathVariable UUID id) {
        return importService.get(id);
    }

    @GetMapping(value = "/{id}/report", produces = "text/csv")
    public ResponseEntity<byte[]> report(@PathVariable UUID id) {
        byte[] body = (ImportSchema.BOM + importService.report(id)).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"import-errors-" + id + ".csv\"")
                .body(body);
    }
}
