package com.stockflow.movement;

import java.time.Instant;

public record MovementItemResponse(
        Long id,
        String warehouseCode,
        String sku,
        MovementType type,
        int quantity,
        Instant occurredAt
) {
}
