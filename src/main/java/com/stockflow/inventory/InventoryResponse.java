package com.stockflow.inventory;

public record InventoryResponse(
        String warehouseCode,
        String sku,
        int onHand,
        int reserved,
        int available
) {

    public static InventoryResponse from(Inventory inventory) {
        return new InventoryResponse(
                inventory.getWarehouse().getCode(),
                inventory.getProduct().getSku(),
                inventory.getOnHand(),
                inventory.getReserved(),
                inventory.getAvailable()
        );
    }

    public static InventoryResponse empty(String warehouseCode, String sku) {
        return new InventoryResponse(warehouseCode, sku, 0, 0, 0);
    }
}
