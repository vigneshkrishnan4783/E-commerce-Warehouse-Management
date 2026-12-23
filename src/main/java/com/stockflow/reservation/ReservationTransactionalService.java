package com.stockflow.reservation;

import com.stockflow.catalog.Product;
import com.stockflow.catalog.ProductService;
import com.stockflow.common.error.BusinessConflictException;
import com.stockflow.common.error.ResourceNotFoundException;
import com.stockflow.inventory.Inventory;
import com.stockflow.inventory.InventoryRepository;
import com.stockflow.movement.InventoryMovement;
import com.stockflow.movement.InventoryMovementRepository;
import com.stockflow.movement.MovementType;
import com.stockflow.warehouse.Warehouse;
import com.stockflow.warehouse.WarehouseRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationTransactionalService {

    private final WarehouseRepository warehouseRepository;
    private final ProductService productService;
    private final InventoryRepository inventoryRepository;
    private final InventoryMovementRepository movementRepository;
    private final ReservationRepository reservationRepository;
    private final Clock clock;

    public ReservationTransactionalService(
            WarehouseRepository warehouseRepository,
            ProductService productService,
            InventoryRepository inventoryRepository,
            InventoryMovementRepository movementRepository,
            ReservationRepository reservationRepository,
            Clock clock
    ) {
        this.warehouseRepository = warehouseRepository;
        this.productService = productService;
        this.inventoryRepository = inventoryRepository;
        this.movementRepository = movementRepository;
        this.reservationRepository = reservationRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<ReservationCreationResult> findReplayOrThrowConflict(String idempotencyKey, String requestHash) {
        return reservationRepository.findWithDetailsByIdempotencyKey(idempotencyKey)
                .map(existing -> resolveExisting(existing, requestHash));
    }

    @Transactional
    public ReservationCreationResult createInTransaction(
            String idempotencyKey,
            String requestHash,
            CreateReservationRequest request
    ) {
        Optional<Reservation> existing = reservationRepository.findWithDetailsByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return resolveExisting(existing.get(), requestHash);
        }

        String warehouseCode = request.warehouseCode().trim();
        Warehouse warehouse = warehouseRepository.findByCode(warehouseCode)
                .orElseThrow(() -> new ResourceNotFoundException("WAREHOUSE_NOT_FOUND", "Unknown warehouse code: " + warehouseCode));

        List<RequestedLine> resolvedLines = new ArrayList<>();
        for (ReservationItemRequest item : request.items()) {
            Product product = productService.getBySkuOrThrow(item.sku());
            if (!product.isActive()) {
                throw new BusinessConflictException("INACTIVE_PRODUCT", "Cannot reserve inactive SKU: " + product.getSku());
            }
            resolvedLines.add(new RequestedLine(product, item.quantity()));
        }

        resolvedLines.sort(Comparator.comparing(line -> line.product().getId()));

        List<LockedLine> lockedLines = new ArrayList<>(resolvedLines.size());
        for (RequestedLine line : resolvedLines) {
            Inventory inventory = inventoryRepository
                    .findByWarehouseIdAndProductIdForUpdate(warehouse.getId(), line.product().getId())
                    .orElseThrow(() -> new BusinessConflictException(
                            "INSUFFICIENT_STOCK",
                            "Requested quantity exceeds available units"
                    ));

            if (inventory.getAvailable() < line.quantity()) {
                throw new BusinessConflictException(
                        "INSUFFICIENT_STOCK",
                        "Requested quantity exceeds available units"
                );
            }
            lockedLines.add(new LockedLine(inventory, line.product(), line.quantity()));
        }

        Instant now = Instant.now(clock);
        Reservation reservation = new Reservation(warehouse, idempotencyKey, requestHash, now);
        for (LockedLine locked : lockedLines) {
            reservation.addItem(locked.product(), locked.quantity());
        }
        Reservation savedReservation = reservationRepository.saveAndFlush(reservation);

        for (LockedLine locked : lockedLines) {
            locked.inventory().reserve(locked.quantity(), now);
            inventoryRepository.save(locked.inventory());
            movementRepository.save(new InventoryMovement(
                    warehouse,
                    locked.product(),
                    MovementType.RESERVED,
                    locked.quantity(),
                    now
            ));
        }

        return new ReservationCreationResult(ReservationResponse.from(savedReservation), true);
    }

    @Transactional(readOnly = true)
    public ReservationResponse getById(Long id) {
        Reservation reservation = reservationRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("RESERVATION_NOT_FOUND", "Unknown reservation ID: " + id));
        return ReservationResponse.from(reservation);
    }

    @Transactional
    public ReservationResponse fulfill(Long id) {
        Reservation reservation = reservationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("RESERVATION_NOT_FOUND", "Unknown reservation ID: " + id));

        if (reservation.getStatus() == ReservationStatus.FULFILLED) {
            return ReservationResponse.from(reservation);
        }
        if (reservation.getStatus() == ReservationStatus.CANCELLED) {
            throw new BusinessConflictException(
                    "INVALID_STATE_TRANSITION",
                    "Cannot fulfill a cancelled reservation"
            );
        }

        Instant now = Instant.now(clock);
        List<ReservationItem> sortedItems = reservation.getItems()
                .stream()
                .sorted(Comparator.comparing(item -> item.getProduct().getId()))
                .toList();

        for (ReservationItem item : sortedItems) {
            Inventory inventory = inventoryRepository
                    .findByWarehouseIdAndProductIdForUpdate(reservation.getWarehouse().getId(), item.getProduct().getId())
                    .orElseThrow(() -> new IllegalStateException("Inventory record missing for pending reservation"));
            inventory.fulfill(item.getQuantity(), now);
            inventoryRepository.save(inventory);
            movementRepository.save(new InventoryMovement(
                    reservation.getWarehouse(),
                    item.getProduct(),
                    MovementType.SHIPPED,
                    item.getQuantity(),
                    now
            ));
        }

        reservation.markFulfilled(now);
        return ReservationResponse.from(reservation);
    }

    @Transactional
    public ReservationResponse cancel(Long id) {
        Reservation reservation = reservationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("RESERVATION_NOT_FOUND", "Unknown reservation ID: " + id));

        if (reservation.getStatus() == ReservationStatus.CANCELLED) {
            return ReservationResponse.from(reservation);
        }
        if (reservation.getStatus() == ReservationStatus.FULFILLED) {
            throw new BusinessConflictException(
                    "INVALID_STATE_TRANSITION",
                    "Cannot cancel a fulfilled reservation"
            );
        }

        Instant now = Instant.now(clock);
        List<ReservationItem> sortedItems = reservation.getItems()
                .stream()
                .sorted(Comparator.comparing(item -> item.getProduct().getId()))
                .toList();

        for (ReservationItem item : sortedItems) {
            Inventory inventory = inventoryRepository
                    .findByWarehouseIdAndProductIdForUpdate(reservation.getWarehouse().getId(), item.getProduct().getId())
                    .orElseThrow(() -> new IllegalStateException("Inventory record missing for pending reservation"));
            inventory.release(item.getQuantity(), now);
            inventoryRepository.save(inventory);
            movementRepository.save(new InventoryMovement(
                    reservation.getWarehouse(),
                    item.getProduct(),
                    MovementType.RELEASED,
                    item.getQuantity(),
                    now
            ));
        }

        reservation.markCancelled(now);
        return ReservationResponse.from(reservation);
    }

    private ReservationCreationResult resolveExisting(Reservation existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new BusinessConflictException(
                    "IDEMPOTENCY_CONFLICT",
                    "Idempotency-Key was already used with a different request payload"
            );
        }
        return new ReservationCreationResult(ReservationResponse.from(existing), false);
    }

    private record RequestedLine(Product product, int quantity) {
    }

    private record LockedLine(Inventory inventory, Product product, int quantity) {
    }
}
