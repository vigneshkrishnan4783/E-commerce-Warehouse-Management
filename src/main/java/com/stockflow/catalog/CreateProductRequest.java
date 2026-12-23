package com.stockflow.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateProductRequest(
        @NotBlank(message = "SKU is required")
        @Pattern(
                regexp = "^[A-Z0-9][A-Z0-9._-]{0,63}$",
                message = "SKU must be an uppercase alphanumeric identifier"
        )
        String sku,

        @NotBlank(message = "Product name is required")
        @Size(max = 255, message = "Product name must not exceed 255 characters")
        String name,

        Boolean active
) {
}
