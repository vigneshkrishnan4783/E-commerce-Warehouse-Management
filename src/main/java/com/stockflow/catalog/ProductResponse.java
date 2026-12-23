package com.stockflow.catalog;

public record ProductResponse(String sku, String name, boolean active) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(product.getSku(), product.getName(), product.isActive());
    }
}
