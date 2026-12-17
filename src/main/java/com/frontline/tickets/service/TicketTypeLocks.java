package com.frontline.tickets.service;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * One lock per ticket type, so that reading what is left and saving a claim happen as one
 * step for that ticket type, while claims on other ticket types carry on in parallel.
 */
@Component
public class TicketTypeLocks {

    private final Map<Long, Object> locks = new ConcurrentHashMap<>();

    public <T> T withLock(Long ticketTypeId, Supplier<T> action) {
        // computeIfAbsent is atomic, so every thread gets the same lock object for an id.
        Object lock = locks.computeIfAbsent(ticketTypeId, id -> new Object());
        synchronized (lock) {
            return action.get();
        }
    }
}
