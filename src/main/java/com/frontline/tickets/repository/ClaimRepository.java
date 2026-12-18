package com.frontline.tickets.repository;

import com.frontline.tickets.model.Claim;
import com.frontline.tickets.model.ClaimStatus;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class ClaimRepository {

    private final Map<Long, Claim> store = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    public List<Claim> findAll() {
        return store.values().stream().sorted(Comparator.comparing(Claim::getId)).toList();
    }

    public List<Claim> findByEventId(Long eventId) {
        return findAll().stream().filter(claim -> claim.getEventId().equals(eventId)).toList();
    }

    public List<Claim> findByBuyerNameIgnoringCase(String buyerName) {
        return findAll().stream().filter(claim -> claim.getBuyerName().equalsIgnoreCase(buyerName)).toList();
    }

    public int claimedQuantity(Long ticketTypeId) {
        return store.values().stream()
                .filter(claim -> claim.getTicketTypeId().equals(ticketTypeId))
                .filter(claim -> claim.getStatus() == ClaimStatus.CONFIRMED)
                .mapToInt(Claim::getQuantity)
                .sum();
    }

    public Optional<Claim> findById(Long id) { return Optional.ofNullable(store.get(id)); }

    public Optional<Claim> findByIdempotencyKey(String idempotencyKey) {
        return store.values().stream().filter(claim -> claim.getIdempotencyKey().equals(idempotencyKey)).findFirst();
    }

    public Claim save(Claim claim) {
        Long id = claim.getId() != null ? claim.getId() : sequence.incrementAndGet();
        Claim saved = new Claim(id, claim.getEventId(), claim.getEventName(), claim.getTicketTypeId(),
                claim.getTicketTypeName(), claim.getUnitPrice(), claim.getQuantity(), claim.getBuyerName(),
                claim.getStatus(), claim.getClaimedAt(), claim.getCancelledAt(), claim.getIdempotencyKey());
        store.put(id, saved);
        return saved;
    }
}
