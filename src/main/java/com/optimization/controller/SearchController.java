package com.optimization.controller;

import com.optimization.dto.ApiResponse;
import com.optimization.entity.LRDocument;
import com.optimization.service.SearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Search endpoints — read-only, Elasticsearch-backed.
 *
 * All search goes through Elasticsearch (not PostgreSQL).
 * PostgreSQL is never queried during a search operation.
 */
@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
@Slf4j
public class SearchController {

    private final SearchService searchService;

    @GetMapping("/lr/{lrNumber}")
    public ResponseEntity<ApiResponse<LRDocument>> searchByLR(
            @PathVariable String lrNumber) {

        long start = System.nanoTime();
        log.debug("Search request for LR: {}", lrNumber);

        LRDocument result = searchService.searchByLR(lrNumber);

        // Use nanoseconds for accuracy, convert to ms for response
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        log.debug("Search for LR {} completed in {}ms", lrNumber, elapsedMs);

        return ResponseEntity.ok(ApiResponse.ok(result, elapsedMs));
    }

    @GetMapping("/search-by-lr")
    public ResponseEntity<ApiResponse<LRDocument>> searchByLRParam(
            @RequestParam String lrNumber) {

        return searchByLR(lrNumber);
    }
}
