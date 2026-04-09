package com.optimization;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.optimization.dto.CreateOrderRequest;
import com.optimization.entity.LRDocument;
import com.optimization.entity.OrderEntity;
import com.optimization.exception.DuplicateLRException;
import com.optimization.exception.LRNotFoundException;
import com.optimization.repository.es.LRRepository;
import com.optimization.repository.jpa.OrderRepository;
import com.optimization.service.ElasticSyncService;
import com.optimization.service.OrderService;
import com.optimization.service.SearchService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests covering all requirements from the problem statement.
 *
 * NOTE: These tests require a running PostgreSQL and Elasticsearch instance.
 * For CI/CD, use Testcontainers (add testcontainers dependency) to spin up
 * real instances per test run. Example:
 *
 *   @Container
 *   static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15");
 *   @Container
 *   static ElasticsearchContainer es = new ElasticsearchContainer("elasticsearch:8.13.0");
 *
 * Run with: mvn test (requires local PG + ES on default ports)
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
// @ActiveProfiles("test")  // Uncomment if you add application-test.yaml
@Disabled("Requires local PostgreSQL and Elasticsearch services")
class ElasticsearchOptimizationApplicationTests {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private OrderService orderService;

    @Autowired
    private SearchService searchService;

    @Autowired
    private ElasticSyncService elasticSyncService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private LRRepository lrRepository;

    private static final Long TEST_LR = 9990001L;
    private static final Long TEST_LR_2 = 9990002L;

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    // ─── SETUP / TEARDOWN ────────────────────────────────────────────────────

    @BeforeEach
    void cleanup() {
        // Clean up test data before each test
        orderRepository.deleteById(TEST_LR);
        orderRepository.deleteById(TEST_LR_2);
        lrRepository.deleteById(String.valueOf(TEST_LR));
        lrRepository.deleteById(String.valueOf(TEST_LR_2));
    }

    // ─── TEST 1: Create Order — DB storage ───────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(1)
    @DisplayName("✅ Create order — saved to PostgreSQL")
    void testCreateOrder_savedToPostgres() {
        CreateOrderRequest request = buildRequest(TEST_LR);

        OrderEntity saved = orderService.createOrder(request);

        assertThat(saved).isNotNull();
        assertThat(saved.getLrNumber()).isEqualTo(TEST_LR);
        assertTrue(orderRepository.existsById(TEST_LR),
                "Order should exist in PostgreSQL after createOrder()");
    }

    // ─── TEST 2: Elasticsearch indexing (async — wait for it) ────────────────

    @Test
    @org.junit.jupiter.api.Order(2)
    @DisplayName("✅ Create order — indexed to Elasticsearch (async)")
    void testCreateOrder_indexedToElasticsearch() throws InterruptedException {
        CreateOrderRequest request = buildRequest(TEST_LR);
        orderService.createOrder(request);

        // Wait for async thread pool to complete indexing
        // In production tests, use Awaitility instead of Thread.sleep:
        // Awaitility.await().atMost(5, SECONDS).until(() -> lrRepository.existsById(...))
        Thread.sleep(2000);

        Optional<LRDocument> doc = lrRepository.findById(String.valueOf(TEST_LR));
        assertTrue(doc.isPresent(),
                "Document should be indexed in Elasticsearch after async sync");
        assertThat(doc.get().getLrNumber()).isEqualTo(String.valueOf(TEST_LR));
    }

    // ─── TEST 3: Search by LR number ─────────────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(3)
    @DisplayName("✅ Search by LR number — returns correct document")
    void testSearchByLR_found() throws InterruptedException {
        // Arrange: create order and wait for async index
        orderService.createOrder(buildRequest(TEST_LR));
        Thread.sleep(2000);

        // Act
        long start = System.currentTimeMillis();
        LRDocument result = searchService.searchByLR(String.valueOf(TEST_LR));
        long elapsed = System.currentTimeMillis() - start;

        // Assert correctness
        assertThat(result).isNotNull();
        assertThat(result.getLrNumber()).isEqualTo(String.valueOf(TEST_LR));
        assertThat(result.getOrigin()).isEqualTo("Mumbai");
        assertThat(result.getDestination()).isEqualTo("Pune");

        // Assert performance — must be under 200ms (target is <100ms)
        assertThat(elapsed)
                .as("Search should complete in under 200ms, took: %dms", elapsed)
                .isLessThan(200L);

        System.out.println("🚀 Search response time: " + elapsed + "ms");
    }

    // ─── TEST 4: LR not found ────────────────────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(4)
    @DisplayName("✅ Search for non-existent LR — throws LRNotFoundException")
    void testSearchByLR_notFound() {
        String nonExistentLR = "9999999999";

        assertThatThrownBy(() -> searchService.searchByLR(nonExistentLR))
                .isInstanceOf(LRNotFoundException.class)
                .hasMessageContaining(nonExistentLR);
    }

    // ─── TEST 5: HTTP 404 for missing LR ─────────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(5)
    @DisplayName("✅ GET /api/search/lr/{lrNumber} — 404 for missing LR")
    void testSearchEndpoint_notFound_returns404() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                baseUrl() + "/api/search/lr/9999999999",
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ─── TEST 6: Duplicate LR ────────────────────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(6)
    @DisplayName("✅ Duplicate LR number — throws DuplicateLRException")
    void testCreateOrder_duplicateLR_throwsException() {
        orderService.createOrder(buildRequest(TEST_LR));

        assertThatThrownBy(() -> orderService.createOrder(buildRequest(TEST_LR)))
                .isInstanceOf(DuplicateLRException.class)
                .hasMessageContaining(String.valueOf(TEST_LR));
    }

    // ─── TEST 7: HTTP 409 for duplicate ──────────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(7)
    @DisplayName("✅ POST /api/orders — 409 Conflict for duplicate LR")
    void testCreateEndpoint_duplicateLR_returns409() throws Exception {
        orderService.createOrder(buildRequest(TEST_LR));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        ObjectMapper mapper = new ObjectMapper();
        mapper.findAndRegisterModules(); // For LocalDate serialization
        String body = mapper.writeValueAsString(buildRequest(TEST_LR));

        HttpEntity<String> entity = new HttpEntity<>(body, headers);

        ResponseEntity<String> response = restTemplate.postForEntity(
                baseUrl() + "/api/orders",
                entity,
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    // ─── TEST 8: Missing lrNumber in request ─────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(8)
    @DisplayName("✅ POST /api/orders — 400 Bad Request when lrNumber missing")
    void testCreateEndpoint_missingLrNumber_returns400() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // No lrNumber in body
        String body = """
                {
                  "origin": "Mumbai",
                  "destination": "Pune"
                }
                """;

        HttpEntity<String> entity = new HttpEntity<>(body, headers);
        ResponseEntity<String> response = restTemplate.postForEntity(
                baseUrl() + "/api/orders",
                entity,
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // ─── TEST 9: Bulk sync ────────────────────────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(9)
    @DisplayName("✅ Bulk sync — existing PostgreSQL records indexed to ES")
    void testBulkSync() {
        // Arrange: save directly to DB (bypassing ES sync)
        OrderEntity order1 = toEntity(TEST_LR);
        OrderEntity order2 = toEntity(TEST_LR_2);
        orderRepository.save(order1);
        orderRepository.save(order2);

        // Verify not in ES yet
        assertFalse(lrRepository.existsById(String.valueOf(TEST_LR)));
        assertFalse(lrRepository.existsById(String.valueOf(TEST_LR_2)));

        // Act: bulk sync
        int count = orderService.syncAllToElasticsearch();

        // Assert count (may include other records in the DB)
        assertThat(count).isGreaterThanOrEqualTo(2);

        // Assert both test records now in ES
        assertTrue(lrRepository.existsById(String.valueOf(TEST_LR)),
                "TEST_LR should be in ES after bulk sync");
        assertTrue(lrRepository.existsById(String.valueOf(TEST_LR_2)),
                "TEST_LR_2 should be in ES after bulk sync");
    }

    // ─── TEST 10: Bulk sync via HTTP ─────────────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(10)
    @DisplayName("✅ POST /api/orders/sync — returns sync count")
    void testBulkSyncEndpoint() {
        ResponseEntity<String> response = restTemplate.postForEntity(
                baseUrl() + "/api/orders/sync",
                null,
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("recordsSynced");
    }

    // ─── TEST 11: keyword vs long verification ────────────────────────────────

    @Test
    @org.junit.jupiter.api.Order(11)
    @DisplayName("✅ lrNumber stored as keyword (String) in ES document")
    void testLrNumberIsKeywordInES() throws InterruptedException {
        orderService.createOrder(buildRequest(TEST_LR));
        Thread.sleep(2000);

        LRDocument doc = lrRepository.findById(String.valueOf(TEST_LR)).orElseThrow();

        // lrNumber should be a String (keyword mapping), not Long
        assertThat(doc.getLrNumber()).isInstanceOf(String.class);
        assertThat(doc.getLrNumber()).isEqualTo("9990001");
    }

    // ─── HELPERS ─────────────────────────────────────────────────────────────

    private CreateOrderRequest buildRequest(Long lrNumber) {
        return CreateOrderRequest.builder()
                .lrNumber(lrNumber)
                .bookingDate(LocalDate.of(2024, 6, 15))
                .consignorName("ABC Traders")
                .consigneeName("XYZ Distributors")
                .origin("Mumbai")
                .destination("Pune")
                .vehicleNumber("MH12AB1234")
                .materialType("Electronics")
                .weightKg(500)
                .freightCharge(12500.00)
                .deliveryStatus("PENDING")
                .build();
    }

    private OrderEntity toEntity(Long lrNumber) {
        return OrderEntity.builder()
                .lrNumber(lrNumber)
                .bookingDate(LocalDate.of(2024, 6, 15))
                .consignorName("ABC Traders")
                .consigneeName("XYZ Distributors")
                .origin("Mumbai")
                .destination("Pune")
                .vehicleNumber("MH12AB1234")
                .materialType("Electronics")
                .weightKg(500)
                .freightCharge(12500.00)
                .deliveryStatus("PENDING")
                .build();
    }
}
