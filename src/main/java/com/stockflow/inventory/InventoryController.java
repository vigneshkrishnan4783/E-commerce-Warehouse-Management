package com.stockflow.inventory;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @PostMapping("/stock-receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryResponse receiveStock(@Valid @RequestBody StockReceiptRequest request) {
        return inventoryService.receiveStock(request);
    }

    @GetMapping("/warehouses/{code}/inventory/{sku}")
    public InventoryResponse getInventory(@PathVariable String code, @PathVariable String sku) {
        return inventoryService.getInventory(code, sku);
    }
}
