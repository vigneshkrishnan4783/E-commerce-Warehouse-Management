package com.stockflow.inventory;

import com.stockflow.catalog.Product;
import com.stockflow.catalog.ProductService;
import com.stockflow.common.error.ResourceNotFoundException;
import com.stockflow.warehouse.Warehouse;
import com.stockflow.warehouse.WarehouseRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    private final WarehouseRepository warehouseRepository;
    private final ProductService productService;
    private final InventoryRepository inventoryRepository;
    private final InventoryReceiptExecutor receiptExecutor;

    public InventoryService(
            WarehouseRepository warehouseRepository,
            ProductService productService,
            InventoryRepository inventoryRepository,
            InventoryReceiptExecutor receiptExecutor
    ) {
        this.warehouseRepository = warehouseRepository;
        this.productService = productService;
        this.inventoryRepository = inventoryRepository;
        this.receiptExecutor = receiptExecutor;
    }

    public InventoryResponse receiveStock(StockReceiptRequest request) {
        try {
            return receiptExecutor.executeReceipt(request);
        } catch (DataIntegrityViolationException ex) {
            return receiptExecutor.executeReceipt(request);
        }
    }

    @Transactional(readOnly = true)
    public InventoryResponse getInventory(String warehouseCode, String sku) {
        Warehouse warehouse = warehouseRepository.findByCode(warehouseCode)
                .orElseThrow(() -> new ResourceNotFoundException("WAREHOUSE_NOT_FOUND", "Unknown warehouse code: " + warehouseCode));
        Product product = productService.getBySkuOrThrow(sku);

        return inventoryRepository.findByWarehouseIdAndProductId(warehouse.getId(), product.getId())
                .map(InventoryResponse::from)
                .orElseGet(() -> InventoryResponse.empty(warehouse.getCode(), product.getSku()));
    }
}
