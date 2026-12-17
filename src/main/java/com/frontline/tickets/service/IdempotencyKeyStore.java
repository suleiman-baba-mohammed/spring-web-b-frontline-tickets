package com.frontline.tickets.service;

import com.frontline.tickets.dto.ClaimResponse;
import com.frontline.tickets.exception.IdempotencyKeyReusedException;
import com.frontline.tickets.exception.RequestInProgressException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers every Idempotency-Key that is being processed or has made a claim, so a retried
 * request is answered with the original response instead of issuing a second claim.
 */
@Component
public class IdempotencyKeyStore {

    private sealed interface Entry permits InProgress, Completed {
        ClaimFingerprint fingerprint();
    }

    private record InProgress(ClaimFingerprint fingerprint, Instant reservedAt) implements Entry {}

    private record Completed(ClaimFingerprint fingerprint, ClaimResponse response) implements Entry {}

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    public IdempotencyKeyStore(Clock clock) {
        this.clock = clock;
    }

    /**
     * Reserves the key for this request, or answers a retry.
     *
     * @return the original response if this key already made a claim for the same request;
     *         empty if the key is now reserved and the caller should go on and claim
     * @throws IdempotencyKeyReusedException if the key was used for a different request
     * @throws RequestInProgressException if the same request is still being processed
     */
    public Optional<ClaimResponse> reserve(String key, ClaimFingerprint fingerprint) {
        // putIfAbsent is atomic: of many requests with one key, exactly one sees null and wins.
        Entry existing = entries.putIfAbsent(key, new InProgress(fingerprint, Instant.now(clock)));
        if (existing == null) {
            return Optional.empty();
        }
        if (!existing.fingerprint().equals(fingerprint)) {
            throw new IdempotencyKeyReusedException(key);
        }
        if (existing instanceof Completed completed) {
            return Optional.of(completed.response());
        }
        throw new RequestInProgressException(key);
    }

    /** Records the response of a claim that was made, kept for as long as the claim exists. */
    public void complete(String key, ClaimFingerprint fingerprint, ClaimResponse response) {
        entries.put(key, new Completed(fingerprint, response));
    }

    /** Frees a key whose request ended without a claim. A key that made a claim is never freed. */
    public void release(String key, ClaimFingerprint fingerprint) {
        // Returning null from computeIfPresent removes the entry; returning it unchanged keeps it.
        entries.computeIfPresent(key, (k, entry) ->
                entry instanceof InProgress inProgress && inProgress.fingerprint().equals(fingerprint) ? null : entry);
    }

    /**
     * Frees keys reserved before the cut-off that never made a claim, so a request that hung
     * cannot block its retries for ever. Keys that made a claim are never removed.
     *
     * @return how many keys were freed
     */
    public int releaseStuckSince(Instant cutOff) {
        int released = 0;
        for (Map.Entry<String, Entry> entry : entries.entrySet()) {
            // remove(key, value) only removes if the entry is unchanged, so a key that just
            // completed, or was reserved again, is left alone.
            if (entry.getValue() instanceof InProgress inProgress && inProgress.reservedAt().isBefore(cutOff)
                    && entries.remove(entry.getKey(), inProgress)) {
                released++;
            }
        }
        return released;
    }
}
