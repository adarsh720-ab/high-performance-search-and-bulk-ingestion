package com.optimization.controller;

import com.optimization.dto.ApiResponse;
import com.optimization.dto.BulkImportResult;
import com.optimization.service.BulkOrderImportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/orders/bulk")
@RequiredArgsConstructor
@Slf4j
public class BulkOrderController {

    private final BulkOrderImportService bulkOrderImportService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<BulkImportResult>> uploadCsv(
            @RequestPart("file") MultipartFile file) {

        log.info("Bulk CSV upload started: fileName={}", file.getOriginalFilename());
        BulkImportResult result = bulkOrderImportService.importCsv(file);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.ok(result));
    }
}

