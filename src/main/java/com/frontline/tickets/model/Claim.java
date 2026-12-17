package com.frontline.tickets.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A buyer's claim on tickets. The event and ticket type names and the unit price are copied
 * in at claim time, so the claim still reads correctly after either is changed or deleted.
 * The Idempotency-Key that created it is kept too, so the request behind a claim can be traced.
 */
public class Claim {
    private final Long id;
    private final Long eventId;
    private final String eventName;
    private final Long ticketTypeId;
    private final String ticketTypeName;
    private final BigDecimal unitPrice;
    private final int quantity;
    private final String buyerName;
    private final ClaimStatus status;
    private final Instant claimedAt;
    private final Instant cancelledAt;
    private final String idempotencyKey;

    public Claim(Long id, Long eventId, String eventName, Long ticketTypeId, String ticketTypeName,
                 BigDecimal unitPrice, int quantity, String buyerName, ClaimStatus status,
                 Instant claimedAt, Instant cancelledAt, String idempotencyKey) {
        this.id = id;
        this.eventId = eventId;
        this.eventName = eventName;
        this.ticketTypeId = ticketTypeId;
        this.ticketTypeName = ticketTypeName;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
        this.buyerName = buyerName;
        this.status = status;
        this.claimedAt = claimedAt;
        this.cancelledAt = cancelledAt;
        this.idempotencyKey = idempotencyKey;
    }

    public Long getId() { return id; }
    public Long getEventId() { return eventId; }
    public String getEventName() { return eventName; }
    public Long getTicketTypeId() { return ticketTypeId; }
    public String getTicketTypeName() { return ticketTypeName; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public int getQuantity() { return quantity; }
    public String getBuyerName() { return buyerName; }
    public ClaimStatus getStatus() { return status; }
    public Instant getClaimedAt() { return claimedAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public String getIdempotencyKey() { return idempotencyKey; }

    public BigDecimal getTotalPrice() { return unitPrice.multiply(BigDecimal.valueOf(quantity)); }

    /** A copy of this claim marked cancelled at the given time; this claim is left unchanged. */
    public Claim cancel(Instant at) {
        return new Claim(id, eventId, eventName, ticketTypeId, ticketTypeName, unitPrice, quantity, buyerName,
                ClaimStatus.CANCELLED, claimedAt, at, idempotencyKey);
    }
}
