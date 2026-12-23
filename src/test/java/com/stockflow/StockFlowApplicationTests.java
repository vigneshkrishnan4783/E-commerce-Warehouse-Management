package com.stockflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.warehouse.WarehouseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class StockFlowApplicationTests {

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Test
    void seedsDefaultWarehousesOnStartup() {
        assertThat(warehouseRepository.findByCode("WH-KOC")).isPresent();
        assertThat(warehouseRepository.findByCode("WH-TVM")).isPresent();
    }
}
