package com.stockflow.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.catalog.ProductRepository;
import com.stockflow.inventory.InventoryRepository;
import com.stockflow.movement.InventoryMovementRepository;
import com.stockflow.movement.MovementType;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReservationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private InventoryMovementRepository movementRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @BeforeEach
    void cleanState() {
        reservationRepository.deleteAll();
        movementRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
    }

    @Test
    void enforcesAvailableStockBoundaryAndAtomicMultiItemRollback() throws Exception {
        createProduct("KB-104", "Wireless Keyboard");
        createProduct("MS-201", "Optical Mouse");
        receiveStock("WH-KOC", "KB-104", 5);
        receiveStock("WH-KOC", "MS-201", 1);

        mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "order-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","items":[{"sku":"KB-104","quantity":4}]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.items[0].sku").value("KB-104"))
                .andExpect(jsonPath("$.items[0].quantity").value(4));

        mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "order-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","items":[{"sku":"KB-104","quantity":2}]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "order-partial-fail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "warehouseCode":"WH-KOC",
                                  "items":[
                                    {"sku":"KB-104","quantity":1},
                                    {"sku":"MS-201","quantity":2}
                                  ]
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(5))
                .andExpect(jsonPath("$.reserved").value(4))
                .andExpect(jsonPath("$.available").value(1));

        MvcResult lastUnitResult = mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "order-3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","items":[{"sku":"KB-104","quantity":1}]}
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        long reservationId = objectMapper.readTree(lastUnitResult.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/v1/reservations/{id}", reservationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(reservationId))
                .andExpect(jsonPath("$.status").value("PENDING"));

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(5))
                .andExpect(jsonPath("$.reserved").value(5))
                .andExpect(jsonPath("$.available").value(0));

        assertThat(reservationRepository.count()).isEqualTo(2);
    }

    @Test
    void replaysNormalizedMultiItemIdempotencyKeyWithoutExtraStockOrMovements() throws Exception {
        createProduct("KB-104", "Wireless Keyboard");
        createProduct("MS-201", "Optical Mouse");
        receiveStock("WH-KOC", "KB-104", 10);
        receiveStock("WH-KOC", "MS-201", 10);

        MvcResult first = mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "sales-1001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "warehouseCode":"WH-KOC",
                                  "items":[
                                    {"sku":"MS-201","quantity":2},
                                    {"sku":"KB-104","quantity":3}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andReturn();

        long firstId = objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "sales-1001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "warehouseCode":"WH-KOC",
                                  "items":[
                                    {"sku":"KB-104","quantity":3},
                                    {"sku":"MS-201","quantity":2}
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstId))
                .andExpect(jsonPath("$.status").value("PENDING"));

        mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "sales-1001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "warehouseCode":"WH-KOC",
                                  "items":[
                                    {"sku":"KB-104","quantity":4},
                                    {"sku":"MS-201","quantity":2}
                                  ]
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reserved").value(3));

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/MS-201"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reserved").value(2));

        long reservedMovementCount = movementRepository.findAll()
                .stream()
                .filter(movement -> movement.getType() == MovementType.RESERVED)
                .count();
        assertThat(reservedMovementCount).isEqualTo(2);
    }

    @Test
    void preventsOversellingUnderTwentySimultaneousRequests() throws Exception {
        createProduct("KB-104", "Wireless Keyboard");
        receiveStock("WH-KOC", "KB-104", 5);

        int threadCount = 20;
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                String key = "concurrent-key-" + i;
                Callable<Integer> task = () -> {
                    readyLatch.countDown();
                    startLatch.await(5, TimeUnit.SECONDS);
                    return mockMvc.perform(post("/api/v1/reservations")
                                    .header("Idempotency-Key", key)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {"warehouseCode":"WH-KOC","items":[{"sku":"KB-104","quantity":1}]}
                                            """))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                };
                futures.add(executor.submit(task));
            }

            assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            int createdCount = 0;
            int conflictCount = 0;
            for (Future<Integer> future : futures) {
                int statusCode = future.get(10, TimeUnit.SECONDS);
                if (statusCode == 201) {
                    createdCount++;
                } else if (statusCode == 409) {
                    conflictCount++;
                }
            }

            assertThat(createdCount).isEqualTo(5);
            assertThat(conflictCount).isEqualTo(15);
        } finally {
            executor.shutdownNow();
        }

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(5))
                .andExpect(jsonPath("$.reserved").value(5))
                .andExpect(jsonPath("$.available").value(0));

        assertThat(reservationRepository.count()).isEqualTo(5);
    }

    @Test
    void handlesConcurrentRetriesWithSameIdempotencyKeySafely() throws Exception {
        createProduct("KB-104", "Wireless Keyboard");
        receiveStock("WH-KOC", "KB-104", 10);

        int threadCount = 8;
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        try {
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                Callable<MvcResult> task = () -> {
                    readyLatch.countDown();
                    startLatch.await(5, TimeUnit.SECONDS);
                    return mockMvc.perform(post("/api/v1/reservations")
                                    .header("Idempotency-Key", "same-key-race")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {"warehouseCode":"WH-KOC","items":[{"sku":"KB-104","quantity":3}]}
                                            """))
                            .andReturn();
                };
                futures.add(executor.submit(task));
            }

            assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            int createdCount = 0;
            int replayCount = 0;
            Long canonicalId = null;
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(10, TimeUnit.SECONDS);
                int statusCode = result.getResponse().getStatus();
                JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
                long id = body.get("id").asLong();
                if (canonicalId == null) {
                    canonicalId = id;
                } else {
                    assertThat(id).isEqualTo(canonicalId);
                }
                if (statusCode == 201) {
                    createdCount++;
                } else if (statusCode == 200) {
                    replayCount++;
                }
            }

            assertThat(createdCount).isEqualTo(1);
            assertThat(replayCount).isEqualTo(threadCount - 1);
        } finally {
            executor.shutdownNow();
        }

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reserved").value(3))
                .andExpect(jsonPath("$.available").value(7));
    }

    @Test
    void replaysSameIdempotencyKeyWhenConcurrentRequestExhaustsExactStock() throws Exception {
        createProduct("KB-104", "Wireless Keyboard");
        receiveStock("WH-KOC", "KB-104", 3);

        int threadCount = 6;
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        try {
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                Callable<MvcResult> task = () -> {
                    readyLatch.countDown();
                    startLatch.await(5, TimeUnit.SECONDS);
                    return mockMvc.perform(post("/api/v1/reservations")
                                    .header("Idempotency-Key", "exact-stock-retry")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {"warehouseCode":"WH-KOC","items":[{"sku":"KB-104","quantity":3}]}
                                            """))
                            .andReturn();
                };
                futures.add(executor.submit(task));
            }

            assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            int createdCount = 0;
            int replayCount = 0;
            Long canonicalId = null;
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(10, TimeUnit.SECONDS);
                int statusCode = result.getResponse().getStatus();
                assertThat(statusCode).isIn(200, 201);
                long id = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
                if (canonicalId == null) {
                    canonicalId = id;
                } else {
                    assertThat(id).isEqualTo(canonicalId);
                }
                if (statusCode == 201) {
                    createdCount++;
                } else {
                    replayCount++;
                }
            }

            assertThat(createdCount).isEqualTo(1);
            assertThat(replayCount).isEqualTo(threadCount - 1);
        } finally {
            executor.shutdownNow();
        }

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(3))
                .andExpect(jsonPath("$.reserved").value(3))
                .andExpect(jsonPath("$.available").value(0));
    }

    @Test
    void rejectsMalformedReservationRequestsAndMissingId() throws Exception {
        mockMvc.perform(post("/api/v1/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","items":[{"sku":"KB-104","quantity":1}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MISSING_HEADER"));

        mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "empty-items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","items":[]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "dup-items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "warehouseCode":"WH-KOC",
                                  "items":[
                                    {"sku":"KB-104","quantity":1},
                                    {"sku":"KB-104","quantity":2}
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESERVATION_ITEM"));

        mockMvc.perform(get("/api/v1/reservations/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
    }

    private void createProduct(String sku, String name) throws Exception {
        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","name":"%s","active":true}
                                """.formatted(sku, name)))
                .andExpect(status().isCreated());
    }

    private void receiveStock(String warehouseCode, String sku, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/stock-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"%s","sku":"%s","quantity":%d}
                                """.formatted(warehouseCode, sku, quantity)))
                .andExpect(status().isCreated());
    }
}
