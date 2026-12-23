package com.stockflow.inventory;

import com.stockflow.catalog.Product;
import com.stockflow.catalog.ProductService;
import com.stockflow.common.error.BusinessConflictException;
import com.stockflow.common.error.ResourceNotFoundException;
import com.stockflow.movement.InventoryMovement;
import com.stockflow.movement.InventoryMovementRepository;
import com.stockflow.movement.MovementType;
import com.stockflow.warehouse.Warehouse;
import com.stockflow.warehouse.WarehouseRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    private final WarehouseRepository warehouseRepository;
    private final ProductService productService;
    private final InventoryRepository inventoryRepository;
    private final InventoryMovementRepository movementRepository;
    private final Clock clock;

    public InventoryService(
            WarehouseRepository warehouseRepository,
            ProductService productService,
            InventoryRepository inventoryRepository,
            InventoryMovementRepository movementRepository,
            Clock clock
    ) {
        this.warehouseRepository = warehouseRepository;
        this.productService = productService;
        this.inventoryRepository = inventoryRepository;
        this.movementRepository = movementRepository;
        this.clock = clock;
    }

    @Transactional
    public InventoryResponse receiveStock(StockReceiptRequest request) {
        Warehouse warehouse = findWarehouseOrThrow(request.warehouseCode());
        Product product = productService.getBySkuOrThrow(request.sku());
        if (!product.isActive()) {
            throw new BusinessConflictException("INACTIVE_PRODUCT", "Cannot receive stock for inactive SKU: " + product.getSku());
        }

        Instant now = Instant.now(clock);
        Inventory inventory = inventoryRepository
                .findByWarehouseIdAndProductIdForUpdate(warehouse.getId(), product.getId())
                .orElseGet(() -> new Inventory(warehouse, product, 0, 0, now));

        inventory.receive(request.quantity(), now);
        Inventory saved = inventoryRepository.save(inventory);
        movementRepository.save(new InventoryMovement(warehouse, product, MovementType.RECEIVED, request.quantity(), now));

        return InventoryResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public InventoryResponse getInventory(String warehouseCode, String sku) {
        Warehouse warehouse = findWarehouseOrThrow(warehouseCode);
        Product product = productService.getBySkuOrThrow(sku);

        return inventoryRepository.findByWarehouseIdAndProductId(warehouse.getId(), product.getId())
                .map(InventoryResponse::from)
                .orElseGet(() -> InventoryResponse.empty(warehouse.getCode(), product.getSku()));
    }

    private Warehouse findWarehouseOrThrow(String warehouseCode) {
        return warehouseRepository.findByCode(warehouseCode)
                .orElseThrow(() -> new ResourceNotFoundException("WAREHOUSE_NOT_FOUND", "Unknown warehouse code: " + warehouseCode));
    }
}
