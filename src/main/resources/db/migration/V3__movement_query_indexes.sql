CREATE INDEX idx_movements_warehouse_id_desc
    ON inventory_movements (warehouse_id, id DESC);

CREATE INDEX idx_movements_warehouse_product_id_desc
    ON inventory_movements (warehouse_id, product_id, id DESC);

CREATE INDEX idx_movements_warehouse_type_id_desc
    ON inventory_movements (warehouse_id, type, id DESC);

CREATE INDEX idx_movements_warehouse_occurred_at
    ON inventory_movements (warehouse_id, occurred_at);
