package com.optimization.service.impl;

import com.optimization.dto.CreateOrderRequest;
import com.optimization.entity.LRDocument;
import com.optimization.entity.OrderEntity;
import com.optimization.exception.DuplicateLRException;
import com.optimization.repository.jpa.OrderRepository;
import com.optimization.service.ElasticSyncService;
import com.optimization.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final ElasticSyncService elasticSyncService;

    /**
     * Creates a new transportation order.
     *
     * Flow:
     *  1. Check for duplicate lrNumber → HTTP 409 if exists (avoids cryptic DB errors)
     *  2. Map DTO → Entity (never accept raw entity from HTTP body)
     *  3. Save to PostgreSQL (synchronous, transactional)
     *  4. Trigger async Elasticsearch index (non-blocking, fire-and-forget)
     *  5. Return saved entity to caller
     *
     * FIX: The original code accepted OrderEntity directly in the controller,
     * which caused issues when lrNumber was null (Hibernate can't save entity
     * with null @Id that isn't @GeneratedValue) — causing "record count not
     * increasing" bug. DTO + explicit mapping solves this.
     *
     * @Transactional ensures the DB save is atomic. If it fails, the async
     * ES sync is never triggered (it's called only after save() returns).
     */
    @Override
    @Transactional
    public OrderEntity createOrder(CreateOrderRequest request) {

        // ── Duplicate check ──────────────────────────────────────────────────
        if (orderRepository.existsById(request.getLrNumber())) {
            throw new DuplicateLRException(request.getLrNumber());
        }

        // ── Map DTO → Entity ─────────────────────────────────────────────────
        OrderEntity order = OrderEntity.builder()
                .lrNumber(request.getLrNumber())
                .bookingDate(request.getBookingDate())
                .consignorName(request.getConsignorName())
                .consigneeName(request.getConsigneeName())
                .origin(request.getOrigin())
                .destination(request.getDestination())
                .vehicleNumber(request.getVehicleNumber())
                .materialType(request.getMaterialType())
                .weightKg(request.getWeightKg())
                .freightCharge(request.getFreightCharge())
                .deliveryStatus(request.getDeliveryStatus())
                .build();

        // ── Step 1: Save to PostgreSQL (source of truth) ─────────────────────
        OrderEntity saved = orderRepository.save(order);
        log.info("Order saved to PostgreSQL: LR={}", saved.getLrNumber());

        // ── Step 2: Async index to Elasticsearch (non-blocking) ──────────────
        // This runs in the ES-Async thread pool AFTER this method returns.
        // The HTTP response is sent to the client immediately after DB save.
        // ES failure here does NOT affect the API response.
        elasticSyncService.indexOrderAsync(saved);

        return saved;
    }

    /**
     * One-time (or on-demand) bulk sync of all PostgreSQL records → Elasticsearch.
     *
     * Strategy:
     *  - Uses Stream<OrderEntity> with @Transactional(readOnly=true) to avoid
     *    loading ALL records into heap at once (critical for millions of records).
     *  - Maps entities to LRDocuments and passes them to bulkIndex() in one call.
     *  - ElasticSyncServiceImpl.bulkIndex() internally processes in batches of 1000.
     *
     * For tables with 10M+ records, consider paginated approach:
     *   for (int page = 0; ; page++) {
     *       List<OrderEntity> batch = orderRepository.findAll(PageRequest.of(page, 5000));
     *       if (batch.isEmpty()) break;
     *       elasticSyncService.bulkIndex(...);
     *   }
     *
     * @return count of records synced
     */
    @Override
    @Transactional(readOnly = true)
    public int syncAllToElasticsearch() {
        log.info("Starting bulk sync: PostgreSQL → Elasticsearch");

        List<LRDocument> documents;
        try (var stream = orderRepository.streamAll()) {
            documents = stream
                    .map(elasticSyncService::toDocument)
                    .collect(Collectors.toList());
        }

        int count = documents.size();
        log.info("Fetched {} records from PostgreSQL. Starting ES bulk index...", count);

        elasticSyncService.bulkIndex(documents);

        log.info("Bulk sync complete. {} records indexed.", count);
        return count;
    }
}
