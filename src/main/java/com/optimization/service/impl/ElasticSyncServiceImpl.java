package com.optimization.service.impl;

import com.optimization.entity.LRDocument;
import com.optimization.entity.OrderEntity;
import com.optimization.repository.es.LRRepository;
import com.optimization.service.ElasticSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.mapping.IndexCoordinates;
import org.springframework.data.elasticsearch.core.query.IndexQuery;
import org.springframework.data.elasticsearch.core.query.IndexQueryBuilder;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ElasticSyncServiceImpl implements ElasticSyncService {

    private final LRRepository lrRepository;
    private final ElasticsearchOperations elasticsearchOperations;

    private static final String INDEX_NAME = "lr_index";
    private static final int BULK_BATCH_SIZE = 1000;

    /**
     * Async single-document index.
     * Called after every successful DB save in OrderServiceImpl.
     */
    @Override
    @Async("taskExecutor")
    public void indexOrderAsync(OrderEntity order) {
        try {
            LRDocument doc = toDocument(order);
            lrRepository.save(doc);
            log.debug("Indexed LR {} to Elasticsearch", order.getLrNumber());
        } catch (Exception e) {

            log.error("Elasticsearch async index failed for LR {}: {}",
                    order.getLrNumber(), e.getMessage());
        }
    }

    /**
     * For 1 million records:
     *   - saveAll() loop = 1,000,000 HTTP requests → hours
     *   - bulkIndex() in batches = 1,000 HTTP requests → minutes
     */
    @Override
    public void bulkIndex(List<LRDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return;
        }

        IndexCoordinates indexCoordinates = IndexCoordinates.of(INDEX_NAME);
        int total = documents.size();
        int indexed = 0;

        // Process in batches to avoid overwhelming ES and running out of memory
        for (int i = 0; i < total; i += BULK_BATCH_SIZE) {
            int end = Math.min(i + BULK_BATCH_SIZE, total);
            List<LRDocument> batch = documents.subList(i, end);

            List<IndexQuery> queries = batch.stream()
                    .map(doc -> new IndexQueryBuilder()
                            .withId(doc.getId())      // Explicit _id = lrNumber
                            .withObject(doc)
                            .build())
                    .collect(Collectors.toList());

            try {
                elasticsearchOperations.bulkIndex(queries, indexCoordinates);
                indexed += batch.size();
                log.info("Bulk indexed batch {}/{} documents", indexed, total);
            } catch (Exception e) {
                log.error("Bulk index failed for batch starting at index {}: {}", i, e.getMessage());
                // Continue with next batch — partial success is better than full failure
            }
        }

        // Refresh index so newly indexed documents are immediately searchable
        // (default refresh_interval=1s means they'd appear within 1 second anyway,
        //  but after bulk sync users expect immediate searchability)
        try {
            elasticsearchOperations.indexOps(LRDocument.class).refresh();
            log.info("Index refreshed after bulk sync of {} documents", total);
        } catch (Exception e) {
            log.warn("Index refresh after bulk sync failed: {}", e.getMessage());
        }
    }

    /**
     * Maps OrderEntity → LRDocument.
     * Centralised here so both single-index and bulk-index use the same mapping logic.
     */
    @Override
    public LRDocument toDocument(OrderEntity order) {
        return LRDocument.builder()
                .id(String.valueOf(order.getLrNumber()))         // ES _id = lrNumber string
                .lrNumber(String.valueOf(order.getLrNumber()))   // Keyword field for search
                .bookingDate(order.getBookingDate())
                .consignorName(order.getConsignorName())
                .consigneeName(order.getConsigneeName())
                .origin(order.getOrigin())
                .destination(order.getDestination())
                .vehicleNumber(order.getVehicleNumber())
                .materialType(order.getMaterialType())
                .weightKg(order.getWeightKg())
                .freightCharge(order.getFreightCharge())
                .deliveryStatus(order.getDeliveryStatus())
                .build();
    }
}
