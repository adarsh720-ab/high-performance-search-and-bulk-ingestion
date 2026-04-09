package com.optimization.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.*;

import java.time.LocalDate;

/**
 * Elasticsearch document — the search-optimized mirror of OrderEntity.
 *
 * ─── KEY DESIGN DECISION: KEYWORD vs LONG for lrNumber ─────────────────────
 *
 * WHY keyword IS CORRECT for lrNumber (even though it's purely numeric):
 *
 *  1. EXACT MATCH semantics:
 *     - keyword uses a "term" query — O(1) dictionary lookup in the inverted index.
 *     - long also supports "term" query for exact match, so speed is equal.
 *     - BUT: keyword never gets analyzed/tokenized. A value "1001234" stored as
 *       keyword is always retrieved as "1001234". A long stored as long can be
 *       mis-queried if you pass the value as a string in the wrong query type.
 *
 *  2. NO RANGE QUERIES needed:
 *     - long shines for range queries (find LRs between 100000 and 200000).
 *     - You only search by EXACT lr_number — keyword is a perfect fit.
 *
 *  3. LEADING ZEROS & format safety:
 *     - If an LR number ever gains a prefix (e.g., "LR-1001234"), long breaks.
 *     - keyword handles any string representation safely.
 *
 *  4. AGGREGATIONS & SORTING:
 *     - keyword fields support exact aggregations (terms agg) and lexicographic sort.
 *     - For numeric sort you'd need long — but you don't sort by LR number.
 *
 *  5. INDEX SIZE:
 *     - keyword for a 7-10 digit number uses ~same space as long.
 *     - No practical difference at millions of records.
 *
 * CONCLUSION: Use keyword. Store lrNumber as String in the document.
 * ─────────────────────────────────────────────────────────────────────────────
 *
 * FIX (Mapping mismatch issue):
 *   - All text fields that you DON'T full-text search: use FieldType.Keyword
 *   - Fields you full-text search (consignorName etc.): use FieldType.Text with keyword sub-field
 *   - Numeric fields: keep as Integer / Double — Spring Data ES maps them correctly
 *   - Date: use FieldType.Date with explicit format
 *
 * FIX (Index recreation):
 *   - createIndex = true (default) only creates the index if it doesn't exist.
 *   - If you change mappings after index creation, ES does NOT auto-update them.
 *   - You must DELETE the index and let it recreate, or use the PUT mapping API.
 *   - Setting writeTypeHints = WriteTypeHints.DONT_WRITE prevents ES from adding
 *     a hidden "_class" field to every document (cleaner documents).
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Document(indexName = "lr_index")
@Setting(
    // Tune for read-heavy exact-match workloads:
    // - 1 shard is fine for up to ~50GB of data (millions of LR records)
    // - 1 replica for HA; set to 0 during bulk indexing for speed, then restore
    shards = 1,
    replicas = 1,
    refreshInterval = "1s"    // Default; reduce to "30s" during bulk load for speed
)
public class LRDocument {

    /**
     * FIX: Use lrNumber (as String) as the ES document _id too.
     * This makes GET-by-id possible (O(1)) and prevents duplicate documents
     * if indexOrder is called twice for the same LR (upsert semantics).
     */
    @Id
    private String id;  // Will be set to String.valueOf(lrNumber)

    /**
     * THE critical field. FieldType.Keyword = no analysis, exact match only.
     * term query on this field is O(log N) → sub-millisecond at millions of docs.
     */
    @Field(type = FieldType.Keyword)
    private String lrNumber;

    /**
     * Use FieldType.Date with the format matching what you store.
     * Storing LocalDate.toString() gives "yyyy-MM-dd" — match it here.
     * FIX: Without explicit format, ES may reject or misparse date strings.
     */
    @Field(type = FieldType.Date, format = DateFormat.year_month_day)
    private LocalDate bookingDate;

    /**
     * Text fields with a keyword sub-field.
     * - text: enables full-text search (if you add that feature later)
     * - keyword sub-field: enables exact match + aggregations
     * FIX: Without keyword sub-field, you can't do exact match on analyzed text fields.
     */
    @MultiField(
        mainField = @Field(type = FieldType.Text),
        otherFields = { @InnerField(suffix = "keyword", type = FieldType.Keyword) }
    )
    private String consignorName;

    @MultiField(
        mainField = @Field(type = FieldType.Text),
        otherFields = { @InnerField(suffix = "keyword", type = FieldType.Keyword) }
    )
    private String consigneeName;

    @Field(type = FieldType.Keyword)
    private String origin;

    @Field(type = FieldType.Keyword)
    private String destination;

    @Field(type = FieldType.Keyword)
    private String vehicleNumber;

    @Field(type = FieldType.Keyword)
    private String materialType;

    @Field(type = FieldType.Integer)
    private Integer weightKg;

    @Field(type = FieldType.Double)
    private Double freightCharge;

    @Field(type = FieldType.Keyword)
    private String deliveryStatus;
}
