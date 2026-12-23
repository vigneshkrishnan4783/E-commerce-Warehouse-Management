package com.stockflow.movement;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.catalog.Product;
import com.stockflow.catalog.ProductRepository;
import com.stockflow.inventory.InventoryRepository;
import com.stockflow.reservation.ReservationRepository;
import com.stockflow.warehouse.Warehouse;
import com.stockflow.warehouse.WarehouseRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MovementHistoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private InventoryMovementRepository movementRepository;

    private Warehouse whKoc;
    private Warehouse whTvm;
    private Product keyboard;
    private Product mouse;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        movementRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();

        whKoc = warehouseRepository.findByCode("WH-KOC").orElseThrow();
        whTvm = warehouseRepository.findByCode("WH-TVM").orElseThrow();
        keyboard = productRepository.save(new Product("KB-104", "Wireless Keyboard", true, Instant.parse("2026-01-10T00:00:00Z")));
        mouse = productRepository.save(new Product("MS-201", "Optical Mouse", true, Instant.parse("2026-01-10T00:00:00Z")));
    }

    @Test
    void paginatesWithStableCursorEvenWhenNewMovementsArrive() throws Exception {
        InventoryMovement m1 = movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 10, Instant.parse("2026-01-15T09:00:00Z"))
        );
        InventoryMovement m2 = movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 20, Instant.parse("2026-01-15T10:00:00Z"))
        );
        InventoryMovement m3 = movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 5, Instant.parse("2026-01-15T10:30:00Z"))
        );

        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-KOC")
                        .param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].id").value(m3.getId()))
                .andExpect(jsonPath("$.items[1].id").value(m2.getId()))
                .andExpect(jsonPath("$.nextCursor").value(m2.getId()));

        movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 99, Instant.parse("2026-01-15T11:00:00Z"))
        );

        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-KOC")
                        .param("limit", "2")
                        .param("cursor", String.valueOf(m2.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(m1.getId()))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void returnsNullNextCursorWhenRowCountMatchesLimitExactly() throws Exception {
        movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 10, Instant.parse("2026-01-15T09:00:00Z"))
        );
        movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 20, Instant.parse("2026-01-15T10:00:00Z"))
        );

        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-KOC")
                        .param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void filtersBySkuTypeAndHalfOpenOffsetTimeRange() throws Exception {
        movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 10, Instant.parse("2026-01-15T09:59:59Z"))
        );
        InventoryMovement matching = movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 20, Instant.parse("2026-01-15T10:00:00Z"))
        );
        movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RESERVED, 5, Instant.parse("2026-01-15T10:15:00Z"))
        );
        movementRepository.save(
                new InventoryMovement(whKoc, mouse, MovementType.RECEIVED, 7, Instant.parse("2026-01-15T10:15:00Z"))
        );
        movementRepository.save(
                new InventoryMovement(whTvm, keyboard, MovementType.RECEIVED, 8, Instant.parse("2026-01-15T10:15:00Z"))
        );
        movementRepository.save(
                new InventoryMovement(whKoc, keyboard, MovementType.RECEIVED, 15, Instant.parse("2026-01-15T11:00:00Z"))
        );

        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-KOC")
                        .param("sku", "KB-104")
                        .param("type", "RECEIVED")
                        .param("from", "2026-01-15T15:30:00+05:30")
                        .param("to", "2026-01-15T16:30:00+05:30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(matching.getId()))
                .andExpect(jsonPath("$.items[0].sku").value("KB-104"))
                .andExpect(jsonPath("$.items[0].type").value("RECEIVED"))
                .andExpect(jsonPath("$.items[0].quantity").value(20))
                .andExpect(jsonPath("$.items[0].occurredAt").value("2026-01-15T10:00:00Z"))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void rejectsInvalidLimitTimeRangeAndUnknownWarehouse() throws Exception {
        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-KOC")
                        .param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LIMIT"));

        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-KOC")
                        .param("limit", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LIMIT"));

        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-KOC")
                        .param("from", "2026-01-15T12:00:00Z")
                        .param("to", "2026-01-15T12:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TIME_RANGE"));

        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-KOC")
                        .param("from", "2026-01-15T13:00:00Z")
                        .param("to", "2026-01-15T12:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TIME_RANGE"));

        mockMvc.perform(get("/api/v1/movements")
                        .param("warehouseCode", "WH-UNKNOWN"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WAREHOUSE_NOT_FOUND"));
    }
}
