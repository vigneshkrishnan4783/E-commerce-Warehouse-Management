package com.stockflow.inventory;

import com.stockflow.catalog.Product;
import com.stockflow.common.error.BusinessConflictException;
import com.stockflow.warehouse.Warehouse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

@Entity
@Table(
        name = "inventory",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_inventory_warehouse_product",
                columnNames = {"warehouse_id", "product_id"}
        )
)
public class Inventory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false, updatable = false)
    private Warehouse warehouse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "on_hand", nullable = false)
    private int onHand;

    @Column(nullable = false)
    private int reserved;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Inventory() {
    }

    public Inventory(Warehouse warehouse, Product product, int onHand, int reserved, Instant updatedAt) {
        this.warehouse = warehouse;
        this.product = product;
        this.onHand = onHand;
        this.reserved = reserved;
        this.updatedAt = updatedAt;
    }

    public Long getId() {
        return id;
    }

    public Warehouse getWarehouse() {
        return warehouse;
    }

    public Product getProduct() {
        return product;
    }

    public int getOnHand() {
        return onHand;
    }

    public int getReserved() {
        return reserved;
    }

    public int getAvailable() {
        return onHand - reserved;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void receive(int quantity, Instant timestamp) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Receipt quantity must be positive");
        }
        this.onHand = Math.addExact(this.onHand, quantity);
        this.updatedAt = timestamp;
    }

    public void reserve(int quantity, Instant timestamp) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Reservation quantity must be positive");
        }
        if (quantity > getAvailable()) {
            throw new BusinessConflictException("INSUFFICIENT_STOCK", "Requested quantity exceeds available units");
        }
        this.reserved = Math.addExact(this.reserved, quantity);
        this.updatedAt = timestamp;
    }

    public void fulfill(int quantity, Instant timestamp) {
        if (quantity <= 0 || quantity > this.reserved || quantity > this.onHand) {
            throw new IllegalStateException("Invalid fulfillment quantity against current stock invariants");
        }
        this.onHand -= quantity;
        this.reserved -= quantity;
        this.updatedAt = timestamp;
    }

    public void release(int quantity, Instant timestamp) {
        if (quantity <= 0 || quantity > this.reserved) {
            throw new IllegalStateException("Invalid release quantity against current reserved stock");
        }
        this.reserved -= quantity;
        this.updatedAt = timestamp;
    }
}
