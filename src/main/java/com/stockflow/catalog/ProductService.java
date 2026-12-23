package com.stockflow.catalog;

import com.stockflow.common.error.BusinessConflictException;
import com.stockflow.common.error.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final Clock clock;

    public ProductService(ProductRepository productRepository, Clock clock) {
        this.productRepository = productRepository;
        this.clock = clock;
    }

    @Transactional
    public ProductResponse createProduct(CreateProductRequest request) {
        if (productRepository.existsBySku(request.sku())) {
            throw new BusinessConflictException("DUPLICATE_SKU", "Product with SKU already exists: " + request.sku());
        }

        boolean active = request.active() == null || request.active();
        Product product = new Product(request.sku(), request.name().trim(), active, Instant.now(clock));

        try {
            Product saved = productRepository.saveAndFlush(product);
            return ProductResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessConflictException("DUPLICATE_SKU", "Product with SKU already exists: " + request.sku());
        }
    }

    @Transactional(readOnly = true)
    public Product getBySkuOrThrow(String sku) {
        return productRepository.findBySku(sku)
                .orElseThrow(() -> new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Unknown product SKU: " + sku));
    }
}
