package com.optimization.service;

import com.optimization.dto.BulkImportResult;
import org.springframework.web.multipart.MultipartFile;

public interface BulkOrderImportService {
    BulkImportResult importCsv(MultipartFile file);
}

