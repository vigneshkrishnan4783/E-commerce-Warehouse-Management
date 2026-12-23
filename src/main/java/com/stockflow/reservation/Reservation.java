package com.stockflow.reservation;

import com.stockflow.catalog.Product;
import com.stockflow.warehouse.Warehouse;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Entity
@Table(name = "reservations")
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false, updatable = false)
    private Warehouse warehouse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, updatable = false, length = 64)
    private String requestHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "reservation", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ReservationItem> items = new ArrayList<>();

    protected Reservation() {
    }

    public Reservation(
            Warehouse warehouse,
            String idempotencyKey,
            String requestHash,
            Instant timestamp
    ) {
        this.warehouse = warehouse;
        this.status = ReservationStatus.PENDING;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.createdAt = timestamp;
        this.updatedAt = timestamp;
    }

    public void addItem(Product product, int quantity) {
        this.items.add(new ReservationItem(this, product, quantity));
    }

    public void markFulfilled(Instant timestamp) {
        this.status = ReservationStatus.FULFILLED;
        this.updatedAt = timestamp;
    }

    public void markCancelled(Instant timestamp) {
        this.status = ReservationStatus.CANCELLED;
        this.updatedAt = timestamp;
    }

    public Long getId() {
        return id;
    }

    public Warehouse getWarehouse() {
        return warehouse;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<ReservationItem> getItems() {
        return Collections.unmodifiableList(items);
    }
}
