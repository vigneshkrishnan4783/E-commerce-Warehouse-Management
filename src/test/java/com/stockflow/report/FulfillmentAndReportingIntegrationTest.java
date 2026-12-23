package com.stockflow.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.catalog.Product;
import com.stockflow.catalog.ProductRepository;
import com.stockflow.inventory.InventoryRepository;
import com.stockflow.movement.InventoryMovement;
import com.stockflow.movement.InventoryMovementRepository;
import com.stockflow.movement.MovementType;
import com.stockflow.reservation.ReservationRepository;
import com.stockflow.reservation.ReservationStatus;
import com.stockflow.warehouse.Warehouse;
import com.stockflow.warehouse.WarehouseRepository;
import java.time.Instant;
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
class FulfillmentAndReportingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private InventoryMovementRepository movementRepository;

    @Autowired
    private ReservationRepository reservationRepository;

    @BeforeEach
    void cleanState() {
        reservationRepository.deleteAll();
        movementRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
    }

    @Test
    void fulfillsAndCancelsReservationsWithIdempotentTerminalRetriesAndConflictDetection() throws Exception {
        createProduct("KB-104", "Wireless Keyboard");
        receiveStock("WH-KOC", "KB-104", 20);

        long resFive = createReservation("key-5", "WH-KOC", "KB-104", 5);
        long resTwo = createReservation("key-2", "WH-KOC", "KB-104", 2);

        mockMvc.perform(post("/api/v1/reservations/{id}/fulfill", resFive))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(resFive))
                .andExpect(jsonPath("$.status").value("FULFILLED"));

        mockMvc.perform(post("/api/v1/reservations/{id}/fulfill", resFive))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FULFILLED"));

        mockMvc.perform(post("/api/v1/reservations/{id}/cancel", resFive))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", "key-5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"WH-KOC","items":[{"sku":"KB-104","quantity":5}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(resFive))
                .andExpect(jsonPath("$.status").value("FULFILLED"));

        mockMvc.perform(post("/api/v1/reservations/{id}/cancel", resTwo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(resTwo))
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/reservations/{id}/cancel", resTwo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/reservations/{id}/fulfill", resTwo))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(15))
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(15));

        List<InventoryMovement> movements = movementRepository.findByWarehouseCodeAndProductSkuOrderByIdDesc("WH-KOC", "KB-104");
        assertThat(movements.stream().filter(m -> m.getType() == MovementType.SHIPPED).count()).isEqualTo(1);
        assertThat(movements.stream().filter(m -> m.getType() == MovementType.RELEASED).count()).isEqualTo(1);
    }

    @Test
    void allowsExactlyOneWinnerInConcurrentFulfillAndCancelRace() throws Exception {
        createProduct("KB-104", "Wireless Keyboard");
        receiveStock("WH-KOC", "KB-104", 20);
        long reservationId = createReservation("race-key", "WH-KOC", "KB-104", 5);

        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Callable<Integer> fulfillTask = () -> {
                readyLatch.countDown();
                startLatch.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/v1/reservations/{id}/fulfill", reservationId))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            };

            Callable<Integer> cancelTask = () -> {
                readyLatch.countDown();
                startLatch.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/v1/reservations/{id}/cancel", reservationId))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            };

            Future<Integer> fulfillFuture = executor.submit(fulfillTask);
            Future<Integer> cancelFuture = executor.submit(cancelTask);

            assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            int fulfillStatus = fulfillFuture.get(10, TimeUnit.SECONDS);
            int cancelStatus = cancelFuture.get(10, TimeUnit.SECONDS);

            assertThat(List.of(fulfillStatus, cancelStatus)).containsExactlyInAnyOrder(200, 409);

            ReservationStatus finalStatus = reservationRepository.findById(reservationId).orElseThrow().getStatus();
            if (finalStatus == ReservationStatus.FULFILLED) {
                mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.onHand").value(15))
                        .andExpect(jsonPath("$.reserved").value(0))
                        .andExpect(jsonPath("$.available").value(15));
                assertThat(movementRepository.findAll().stream().filter(m -> m.getType() == MovementType.SHIPPED).count()).isEqualTo(1);
                assertThat(movementRepository.findAll().stream().filter(m -> m.getType() == MovementType.RELEASED).count()).isZero();
            } else {
                assertThat(finalStatus).isEqualTo(ReservationStatus.CANCELLED);
                mockMvc.perform(get("/api/v1/warehouses/WH-KOC/inventory/KB-104"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.onHand").value(20))
                        .andExpect(jsonPath("$.reserved").value(0))
                        .andExpect(jsonPath("$.available").value(20));
                assertThat(movementRepository.findAll().stream().filter(m -> m.getType() == MovementType.RELEASED).count()).isEqualTo(1);
                assertThat(movementRepository.findAll().stream().filter(m -> m.getType() == MovementType.SHIPPED).count()).isZero();
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aggregatesDailyActivityUsingAsiaKolkataHalfOpenDayWindow() throws Exception {
        Warehouse whKoc = warehouseRepository.findByCode("WH-KOC").orElseThrow();
        Product keyboard = productRepository.save(new Product("KB-104", "Wireless Keyboard", true, Instant.parse("2026-01-10T00:00:00Z")));
        Product mouse = productRepository.save(new Product("MS-201", "Optical Mouse", true, Instant.parse("2026-01-10T00:00:00Z")));

        movementRepository.save(new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 99, Instant.parse("2026-01-15T18:29:59Z")));
        movementRepository.save(new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 20, Instant.parse("2026-01-15T18:45:00Z")));
        movementRepository.save(new InventoryMovement(whKoc, keyboard, MovementType.RESERVED, 7, Instant.parse("2026-01-16T05:00:00Z")));
        movementRepository.save(new InventoryMovement(whKoc, keyboard, MovementType.RELEASED, 2, Instant.parse("2026-01-16T06:00:00Z")));
        movementRepository.save(new InventoryMovement(whKoc, keyboard, MovementType.SHIPPED, 5, Instant.parse("2026-01-16T10:00:00Z")));
        movementRepository.save(new InventoryMovement(whKoc, mouse, MovementType.RECEIVED, 10, Instant.parse("2026-01-16T18:29:59Z")));
        movementRepository.save(new InventoryMovement(whKoc, mouse, MovementType.RECEIVED, 50, Instant.parse("2026-01-16T18:30:00Z")));

        mockMvc.perform(get("/api/v1/reports/daily-activity")
                        .param("warehouseCode", "WH-KOC")
                        .param("date", "2026-01-16"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warehouseCode").value("WH-KOC"))
                .andExpect(jsonPath("$.date").value("2026-01-16"))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].sku").value("KB-104"))
                .andExpect(jsonPath("$.items[0].received").value(20))
                .andExpect(jsonPath("$.items[0].reserved").value(7))
                .andExpect(jsonPath("$.items[0].released").value(2))
                .andExpect(jsonPath("$.items[0].shipped").value(5))
                .andExpect(jsonPath("$.items[1].sku").value("MS-201"))
                .andExpect(jsonPath("$.items[1].received").value(10))
                .andExpect(jsonPath("$.items[1].reserved").value(0))
                .andExpect(jsonPath("$.items[1].released").value(0))
                .andExpect(jsonPath("$.items[1].shipped").value(0))
                .andExpect(jsonPath("$.totals.received").value(30))
                .andExpect(jsonPath("$.totals.reserved").value(7))
                .andExpect(jsonPath("$.totals.released").value(2))
                .andExpect(jsonPath("$.totals.shipped").value(5));

        mockMvc.perform(get("/api/v1/reports/daily-activity")
                        .param("warehouseCode", "WH-KOC")
                        .param("date", "2026-01-20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.totals.received").value(0))
                .andExpect(jsonPath("$.totals.reserved").value(0))
                .andExpect(jsonPath("$.totals.released").value(0))
                .andExpect(jsonPath("$.totals.shipped").value(0));

        mockMvc.perform(get("/api/v1/reports/daily-activity")
                        .param("warehouseCode", "WH-UNKNOWN")
                        .param("date", "2026-01-16"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WAREHOUSE_NOT_FOUND"));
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

    private long createReservation(String key, String warehouseCode, String sku, int quantity) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/reservations")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseCode":"%s","items":[{"sku":"%s","quantity":%d}]}
                                """.formatted(warehouseCode, sku, quantity)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }
}
