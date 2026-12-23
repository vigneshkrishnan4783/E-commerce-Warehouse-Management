package com.stockflow.report;

import com.stockflow.movement.MovementType;

public record SkuMovementTotal(String sku, MovementType type, long totalQuantity) {
}
