package com.frontline.tickets.service;

import com.frontline.tickets.config.ClaimProperties;
import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.dto.ClaimResponse;
import com.frontline.tickets.exception.InvalidFieldException;
import com.frontline.tickets.exception.NotFoundException;
import com.frontline.tickets.exception.SoldOutException;
import com.frontline.tickets.exception.TicketTypeNotInEventException;
import com.frontline.tickets.model.Claim;
import com.frontline.tickets.model.ClaimStatus;
import com.frontline.tickets.model.Event;
import com.frontline.tickets.model.TicketType;
import com.frontline.tickets.repository.ClaimRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class ClaimService {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    static final int MAX_KEY_LENGTH = 255;

    private final ClaimRepository claims;
    private final EventService events;
    private final TicketTypeService ticketTypes;
    private final TicketTypeLocks locks;
    private final IdempotencyKeyStore keys;
    private final ClaimProperties properties;
    private final Clock clock;

    public ClaimService(ClaimRepository claims, EventService events, TicketTypeService ticketTypes,
                        TicketTypeLocks locks, IdempotencyKeyStore keys, ClaimProperties properties, Clock clock) {
        this.claims = claims;
        this.events = events;
        this.ticketTypes = ticketTypes;
        this.locks = locks;
        this.keys = keys;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Claims tickets once per Idempotency-Key: validate, reserve the key, then issue. A retry
     * with the same key and request gets the original response; nothing is issued twice.
     */
    public ClaimOutcome create(Long eventId, String idempotencyKey, ClaimRequest request) {
        requireValidKey(idempotencyKey);
        requireWithinMaxQuantity(request.quantity());
        ClaimFingerprint fingerprint = new ClaimFingerprint(eventId, request.ticketTypeId(), request.quantity(),
                request.buyerName().trim());

        Optional<ClaimResponse> original = keys.reserve(idempotencyKey, fingerprint);
        if (original.isPresent()) {
            return new ClaimOutcome(original.get(), true);
        }
        boolean claimIssued = false;
        try {
            ClaimResponse created = issue(eventId, idempotencyKey, request);
            claimIssued = true;
            keys.complete(idempotencyKey, fingerprint, created);
            return new ClaimOutcome(created, false);
        } finally {
            // Any failure before the claim was saved, expected or not, frees the key for a retry.
            if (!claimIssued) {
                keys.release(idempotencyKey, fingerprint);
            }
        }
    }

    private ClaimResponse issue(Long eventId, String idempotencyKey, ClaimRequest request) {
        Event event = events.find(eventId);
        Long ticketTypeId = request.ticketTypeId();
        // Checked before locking, so an unknown id never gets a lock of its own.
        findTicketType(eventId, ticketTypeId);
        Claim saved = locks.withLock(ticketTypeId, () -> {
            // Read again inside the lock: a PUT may have changed capacity or price since the check above.
            TicketType ticketType = findTicketType(eventId, ticketTypeId);
            int remaining = Math.max(0, ticketType.getCapacity() - claims.claimedQuantity(ticketTypeId));
            if (request.quantity() > remaining) {
                throw new SoldOutException(ticketTypeId, ticketType.getName(), request.quantity(), remaining);
            }
            return claims.save(new Claim(null, eventId, event.getName(), ticketTypeId, ticketType.getName(),
                    ticketType.getPrice(), request.quantity(), request.buyerName().trim(), ClaimStatus.CONFIRMED,
                    Instant.now(clock), null, idempotencyKey));
        });
        return toResponse(saved);
    }

    public ClaimResponse get(Long claimId) {
        return toResponse(findClaim(claimId));
    }

    /**
     * Cancels a claim so its tickets go back on sale. Cancelling a cancelled claim changes
     * nothing, so a repeated request is safe without an Idempotency-Key. The Idempotency-Key
     * stays with the claim, so buying again needs a new key.
     */
    public ClaimResponse cancel(Long claimId) {
        Long ticketTypeId = findClaim(claimId).getTicketTypeId();
        // The same lock as claiming, so no claim can count these tickets while they are being returned.
        Claim result = locks.withLock(ticketTypeId, () -> {
            // Read again inside the lock: another cancellation may have finished since the read above.
            Claim claim = findClaim(claimId);
            if (claim.getStatus() == ClaimStatus.CANCELLED) {
                return claim;
            }
            return claims.save(claim.cancel(Instant.now(clock)));
        });
        return toResponse(result);
    }

    private Claim findClaim(Long claimId) {
        return claims.findById(claimId)
                .orElseThrow(() -> new NotFoundException("Claim " + claimId + " not found"));
    }

    public List<ClaimResponse> listForEvent(Long eventId) {
        events.find(eventId);
        return claims.findByEventId(eventId).stream().map(ClaimService::toResponse).toList();
    }

    // A blank filter means no filter, so "?buyerName=" behaves like listing every claim.
    public List<ClaimResponse> list(String buyerName) {
        List<Claim> found = buyerName == null || buyerName.isBlank()
                ? claims.findAll()
                : claims.findByBuyerNameIgnoringCase(buyerName.trim());
        return found.stream().map(ClaimService::toResponse).toList();
    }

    // Checked by hand: Bean Validation on a header would change how body errors are reported.
    private void requireValidKey(String idempotencyKey) {
        if (idempotencyKey == null) {
            throw new InvalidFieldException(IDEMPOTENCY_KEY_HEADER, "is required");
        }
        if (idempotencyKey.isBlank()) {
            throw new InvalidFieldException(IDEMPOTENCY_KEY_HEADER, "must not be blank");
        }
        if (idempotencyKey.length() > MAX_KEY_LENGTH) {
            throw new InvalidFieldException(IDEMPOTENCY_KEY_HEADER,
                    "must be at most " + MAX_KEY_LENGTH + " characters");
        }
    }

    // The maximum comes from configuration, which Bean Validation annotations cannot read.
    private void requireWithinMaxQuantity(int quantity) {
        if (quantity > properties.maxQuantity()) {
            throw new InvalidFieldException("quantity", "must be less than or equal to " + properties.maxQuantity());
        }
    }

    private TicketType findTicketType(Long eventId, Long ticketTypeId) {
        return ticketTypes.findInEvent(eventId, ticketTypeId)
                .orElseThrow(() -> new TicketTypeNotInEventException(eventId, ticketTypeId));
    }

    static ClaimResponse toResponse(Claim c) {
        return new ClaimResponse(c.getId(), c.getEventId(), c.getEventName(), c.getTicketTypeId(),
                c.getTicketTypeName(), c.getUnitPrice(), c.getQuantity(), c.getTotalPrice(), c.getBuyerName(),
                c.getStatus(), c.getClaimedAt(), c.getCancelledAt());
    }
}
