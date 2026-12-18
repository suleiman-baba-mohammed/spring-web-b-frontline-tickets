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
        return findAll().stream().filter(c -> c.getEventId().equals(eventId)).toList();
    }

    public List<Claim> findByBuyerNameIgnoringCase(String buyerName) {
        return findAll().stream().filter(c -> c.getBuyerName().equalsIgnoreCase(buyerName)).toList();
    }

    public int claimedQuantity(Long ticketTypeId) {
        return store.values().stream()
                .filter(c -> c.getTicketTypeId().equals(ticketTypeId) && c.getStatus() == ClaimStatus.CONFIRMED)
                .mapToInt(Claim::getQuantity)
                .sum();
    }

    public Optional<Claim> findById(Long id) { return Optional.ofNullable(store.get(id)); }

    public Optional<Claim> findByIdempotencyKey(String idempotencyKey) {
        return store.values().stream().filter(c -> c.getIdempotencyKey().equals(idempotencyKey)).findFirst();
    }

    public Claim save(Claim c) {
        Long id = c.getId() != null ? c.getId() : sequence.incrementAndGet();
        Claim saved = new Claim(id, c.getEventId(), c.getEventName(), c.getTicketTypeId(), c.getTicketTypeName(),
                c.getUnitPrice(), c.getQuantity(), c.getBuyerName(), c.getStatus(), c.getClaimedAt(),
                c.getCancelledAt(), c.getIdempotencyKey());
        store.put(id, saved);
        return saved;
    }
}
