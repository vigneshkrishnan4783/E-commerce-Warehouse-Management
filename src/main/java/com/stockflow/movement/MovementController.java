package com.stockflow.movement;

import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/movements")
public class MovementController {

    private final MovementQueryService movementQueryService;

    public MovementController(MovementQueryService movementQueryService) {
        this.movementQueryService = movementQueryService;
    }

    @GetMapping
    public MovementPageResponse getMovements(
            @RequestParam String warehouseCode,
            @RequestParam(required = false) String sku,
            @RequestParam(required = false) MovementType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) Long cursor,
            @RequestParam(required = false) Integer limit
    ) {
        return movementQueryService.listMovements(warehouseCode, sku, type, from, to, cursor, limit);
    }
}
