package com.optimization.controller;

import com.optimization.dto.ApiResponse;
import com.optimization.dto.CreateOrderRequest;
import com.optimization.entity.OrderEntity;
import com.optimization.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * FIX: Original OrderController accepted @RequestBody OrderEntity directly.
 * This is a design anti-pattern that caused two real bugs:
 *
 *  Bug 1 — "Record count does not increase":
 *    If client sends JSON without lrNumber, Hibernate receives entity with id=null.
 *    Since lrNumber is @Id without @GeneratedValue, Hibernate treats save() as
 *    an update on null pk and silently does nothing (or throws).
 *    FIXED: @RequestBody CreateOrderRequest + @NotNull on lrNumber + @Valid.
 *    Now missing lrNumber → HTTP 400 before reaching the service layer.
 *
 *  Bug 2 — Exposing internal entity structure to API consumers:
 *    Any change to the DB schema immediately breaks the API contract.
 *    FIXED: DTO decouples API contract from DB schema.
 */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
@Slf4j
public class OrderController {

    private final OrderService service;

    /**
     * POST /api/orders
     * Create a new transportation order.
     *
     * Request body example:
     * {
     *   "lrNumber": 1001234,
     *   "bookingDate": "2024-06-15",
     *   "consignorName": "ABC Traders",
     *   "consigneeName": "XYZ Distributors",
     *   "origin": "Mumbai",
     *   "destination": "Pune",
     *   "vehicleNumber": "MH12AB1234",
     *   "materialType": "Electronics",
     *   "weightKg": 500,
     *   "freightCharge": 12500.00,
     *   "deliveryStatus": "PENDING"
     * }
     *
     * Response: 201 Created with the saved entity
     * Error 400: lrNumber missing or invalid input
     * Error 409: lrNumber already exists
     */
    @PostMapping
    public ResponseEntity<ApiResponse<OrderEntity>> createOrder(
            @Valid @RequestBody CreateOrderRequest request) {

        log.info("Create order request: LR={}", request.getLrNumber());
        OrderEntity saved = service.createOrder(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.ok(saved));
    }

    /**
     * POST /api/orders/sync
     * Bulk sync all PostgreSQL records → Elasticsearch.
     *
     * Use this:
     *  1. When deploying to a new environment (fresh ES index)
     *  2. After any ES index deletion/recreation
     *  3. After any mapping change (delete index → recreate → sync)
     *  4. To repair sync gaps caused by ES downtime
     *
     * This is a SYNCHRONOUS endpoint — it waits until all records are indexed.
     * For very large datasets, consider making it async and returning a job ID.
     */
    @PostMapping("/sync")
    public ResponseEntity<ApiResponse<Map<String, Object>>> syncToElasticsearch() {
        log.info("Bulk sync triggered via API");
        long start = System.currentTimeMillis();

        int count = service.syncAllToElasticsearch();

        long elapsed = System.currentTimeMillis() - start;
        log.info("Bulk sync completed: {} records in {}ms", count, elapsed);

        return ResponseEntity.ok(ApiResponse.ok(
                Map.of(
                        "recordsSynced", count,
                        "durationMs", elapsed
                )
        ));
    }
}
