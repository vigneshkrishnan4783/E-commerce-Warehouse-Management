package com.stockflow.movement;

import com.stockflow.catalog.Product;
import com.stockflow.catalog.ProductRepository;
import com.stockflow.common.error.InvalidRequestException;
import com.stockflow.common.error.ResourceNotFoundException;
import com.stockflow.warehouse.Warehouse;
import com.stockflow.warehouse.WarehouseRepository;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MovementQueryService {

    private static final int DEFAULT_LIMIT = 20;
    private static final int MIN_LIMIT = 1;
    private static final int MAX_LIMIT = 100;

    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final MovementQueryRepository movementQueryRepository;

    public MovementQueryService(
            WarehouseRepository warehouseRepository,
            ProductRepository productRepository,
            MovementQueryRepository movementQueryRepository
    ) {
        this.warehouseRepository = warehouseRepository;
        this.productRepository = productRepository;
        this.movementQueryRepository = movementQueryRepository;
    }

    @Transactional(readOnly = true)
    public MovementPageResponse listMovements(
            String warehouseCode,
            String sku,
            MovementType type,
            OffsetDateTime from,
            OffsetDateTime to,
            Long cursor,
            Integer limit
    ) {
        if (warehouseCode == null || warehouseCode.isBlank()) {
            throw new InvalidRequestException("INVALID_WAREHOUSE_CODE", "warehouseCode must not be blank");
        }

        int resolvedLimit = limit == null ? DEFAULT_LIMIT : limit;
        if (resolvedLimit < MIN_LIMIT || resolvedLimit > MAX_LIMIT) {
            throw new InvalidRequestException("INVALID_LIMIT", "limit must be between 1 and 100");
        }

        if (cursor != null && cursor <= 0) {
            throw new InvalidRequestException("INVALID_CURSOR", "cursor must be a positive integer");
        }

        Instant fromInstant = from != null ? from.toInstant() : null;
        Instant toInstant = to != null ? to.toInstant() : null;
        if (fromInstant != null && toInstant != null && !fromInstant.isBefore(toInstant)) {
            throw new InvalidRequestException("INVALID_TIME_RANGE", "'from' must be strictly before 'to'");
        }

        Warehouse warehouse = warehouseRepository.findByCode(warehouseCode)
                .orElseThrow(() -> new ResourceNotFoundException("WAREHOUSE_NOT_FOUND", "Unknown warehouse code: " + warehouseCode));

        Long productId = null;
        if (sku != null) {
            if (sku.isBlank()) {
                throw new InvalidRequestException("INVALID_SKU", "sku filter must not be blank");
            }
            Optional<Product> product = productRepository.findBySku(sku);
            if (product.isEmpty()) {
                return new MovementPageResponse(List.of(), null);
            }
            productId = product.get().getId();
        }

        MovementFilter filter = new MovementFilter(
                warehouse.getId(),
                productId,
                type,
                fromInstant,
                toInstant,
                cursor,
                resolvedLimit
        );

        List<MovementItemResponse> rows = movementQueryRepository.findMovements(filter, resolvedLimit + 1);
        boolean hasMore = rows.size() > resolvedLimit;
        List<MovementItemResponse> pageItems = hasMore ? List.copyOf(rows.subList(0, resolvedLimit)) : List.copyOf(rows);
        Long nextCursor = hasMore ? pageItems.getLast().id() : null;

        return new MovementPageResponse(pageItems, nextCursor);
    }
}
