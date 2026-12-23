package com.stockflow.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.catalog.ProductRepository;
import com.stockflow.movement.InventoryMovementRepository;
import com.stockflow.movement.MovementType;
import com.stockflow.reservation.ReservationRepository;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CatalogAndStockReceiptIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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
    void createsProductReceivesStockMultipleTimesAndQueriesAvailability() throws Exception {
        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"KB-104","name":"Wireless Keyboard"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("KB-104"))
                .andExpect(jsonPath("$.name").value("Wireless Keyboard"))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warehouseCode").value("WH-KOC"))
                .andExpect(jsonPath("$.sku").value("KB-104"))
                .andExpect(jsonPath("$.onHand").value(0))
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(0));

        mockMvc.perform(post("/api/v1/stock-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","sku":"KB-104","quantity":20}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.onHand").value(20))
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(20));

        mockMvc.perform(post("/api/v1/stock-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","sku":"KB-104","quantity":5}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.onHand").value(25))
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(25));

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(25))
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(25));

        var movements = movementRepository.findByWarehouseCodeAndProductSkuOrderByIdDesc("WH-KOC", "KB-104");
        assertThat(movements).hasSize(2);
        assertThat(movements).allSatisfy(movement -> {
            assertThat(movement.getType()).isEqualTo(MovementType.RECEIVED);
            assertThat(movement.getOccurredAt()).isNotNull();
        });
        assertThat(movements.get(0).getQuantity()).isEqualTo(5);
        assertThat(movements.get(1).getQuantity()).isEqualTo(20);
    }

    @Test
    void rejectsInvalidReceiptsAndDuplicateOrLowercaseSkuWithoutAlteringStock() throws Exception {
        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"kb-104","name":"Lowercase SKU"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"KB-104","name":"Wireless Keyboard","active":true}
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"KB-104","name":"Duplicate Keyboard","active":true}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_SKU"));

        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"KB-OLD","name":"Discontinued Keyboard","active":false}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/api/v1/stock-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","sku":"KB-104","quantity":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/v1/stock-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","sku":"KB-104","quantity":-3}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/v1/stock-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-UNKNOWN","sku":"KB-104","quantity":5}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WAREHOUSE_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/stock-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","sku":"KB-MISSING","quantity":5}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/stock-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","sku":"KB-OLD","quantity":5}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INACTIVE_PRODUCT"));

        assertThat(inventoryRepository.count()).isZero();
        assertThat(movementRepository.count()).isZero();
    }

    @Test
    void handlesConcurrentFirstTimeReceiptsForSameWarehouseAndSku() throws Exception {
        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"KB-RACE","name":"Concurrent Keyboard","active":true}
                                """))
                .andExpect(status().isCreated());

        int threadCount = 6;
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                Callable<Integer> task = () -> {
                    readyLatch.countDown();
                    startLatch.await(5, TimeUnit.SECONDS);
                    return mockMvc.perform(post("/api/v1/stock-receipts")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {"warehouseCode":"WH-KOC","sku":"KB-RACE","quantity":5}
                                            """))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                };
                futures.add(executor.submit(task));
            }

            assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            for (Future<Integer> future : futures) {
                assertThat(future.get(10, TimeUnit.SECONDS)).isEqualTo(201);
            }
        } finally {
            executor.shutdownNow();
        }

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-RACE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(30))
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(30));

        assertThat(movementRepository.findByWarehouseCodeAndProductSkuOrderByIdDesc("WH-KOC", "KB-RACE")).hasSize(6);
    }
}
