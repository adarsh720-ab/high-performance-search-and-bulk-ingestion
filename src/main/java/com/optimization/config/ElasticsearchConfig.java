package com.optimization.config;

import com.optimization.entity.LRDocument;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;

/**
 * Ensures the Elasticsearch index exists with the correct mapping at startup.
 *
 * FIX — Index mapping mismatch issue:
 *   The most common cause of "search not working" is a stale index mapping.
 *   This happens when:
 *     1. You run the app → ES auto-creates index with inferred mapping
 *     2. You change @Field annotations in LRDocument
 *     3. You restart the app → ES does NOT update the mapping (ES is immutable on mapping fields)
 *     4. You try to index a document → ES rejects it (mapping conflict) or silently ignores field
 *
 *   Solution applied here:
 *     - On startup, check if index exists
 *     - If it does NOT exist: create it with the correct mapping from @Document/@Field annotations
 *     - If it DOES exist: log a warning if you need to re-map (can't auto-fix without data loss)
 *
 *   For a mapping change in production:
 *     1. Create a new index (lr_index_v2) with the new mapping
 *     2. Reindex data: POST /_reindex { "source": {"index": "lr_index"}, "dest": {"index": "lr_index_v2"} }
 *     3. Switch alias: point "lr_index" alias to "lr_index_v2"
 *     4. Delete old index
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class ElasticsearchConfig {

    private final ElasticsearchOperations elasticsearchOperations;

    @EventListener(ApplicationReadyEvent.class)
    public void initializeIndex() {
        try {
            IndexOperations indexOps = elasticsearchOperations.indexOps(LRDocument.class);

            if (!indexOps.exists()) {
                log.info("Elasticsearch index 'lr_index' not found. Creating with correct mapping...");
                indexOps.createWithMapping();
                log.info("Index 'lr_index' created successfully with keyword mapping for lrNumber.");
            } else {
                log.info("Elasticsearch index 'lr_index' already exists.");
                // Optional: compare existing mapping with current annotations and warn if different
                // In production, use index aliases + zero-downtime reindex for mapping changes
            }

        } catch (Exception e) {
            // Don't crash the app if ES is unreachable at startup.
            // The app can still handle DB operations; ES sync will fail gracefully per-request.
            log.error("Failed to initialize Elasticsearch index: {}. " +
                    "Search functionality will be unavailable until ES is reachable.", e.getMessage());
        }
    }
}
