package com.stockflow.movement;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {

    List<InventoryMovement> findByWarehouseCodeAndProductSkuOrderByIdDesc(String warehouseCode, String sku);
}
