package com.stockflow.reservation;

import com.stockflow.common.error.BusinessConflictException;
import com.stockflow.common.error.InvalidRequestException;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class ReservationService {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private final ReservationRequestHasher requestHasher;
    private final ReservationTransactionalService transactionalService;

    public ReservationService(
            ReservationRequestHasher requestHasher,
            ReservationTransactionalService transactionalService
    ) {
        this.requestHasher = requestHasher;
        this.transactionalService = transactionalService;
    }

    public ReservationCreationResult createReservation(String idempotencyKey, CreateReservationRequest request) {
        String normalizedKey = validateIdempotencyKey(idempotencyKey);
        validateNoDuplicateSkus(request);

        String requestHash = requestHasher.hash(request);
        Optional<ReservationCreationResult> existing =
                transactionalService.findReplayOrThrowConflict(normalizedKey, requestHash);
        if (existing.isPresent()) {
            return existing.get();
        }

        try {
            return transactionalService.createInTransaction(normalizedKey, requestHash, request);
        } catch (DataIntegrityViolationException ex) {
            return transactionalService.findReplayOrThrowConflict(normalizedKey, requestHash)
                    .orElseThrow(() -> ex);
        } catch (BusinessConflictException ex) {
            if ("INSUFFICIENT_STOCK".equals(ex.getCode())) {
                return transactionalService.findReplayOrThrowConflict(normalizedKey, requestHash)
                        .orElseThrow(() -> ex);
            }
            throw ex;
        }
    }

    public ReservationResponse getReservation(Long id) {
        return transactionalService.getById(id);
    }

    public ReservationResponse fulfillReservation(Long id) {
        return transactionalService.fulfill(id);
    }

    public ReservationResponse cancelReservation(Long id) {
        return transactionalService.cancel(id);
    }

    private String validateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidRequestException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key header must not be blank");
        }
        String trimmed = idempotencyKey.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new InvalidRequestException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must not exceed 128 characters"
            );
        }
        return trimmed;
    }

    private void validateNoDuplicateSkus(CreateReservationRequest request) {
        Set<String> seenSkus = new HashSet<>();
        for (ReservationItemRequest item : request.items()) {
            if (!seenSkus.add(item.sku())) {
                throw new InvalidRequestException(
                        "DUPLICATE_RESERVATION_ITEM",
                        "Duplicate SKU in reservation items: " + item.sku()
                );
            }
        }
    }
}
