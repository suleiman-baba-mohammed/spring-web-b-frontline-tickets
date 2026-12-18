# Design: claiming tickets

Frontline Tickets needs a buyer to claim tickets for an event. The API must issue them,
refuse clearly when a ticket type is sold out, never issue a second claim when the same
request arrives twice, and keep every claim so a disputed purchase can be reconstructed.
This document fixes the resource model, URIs, verbs, status codes and the exact retry
behaviour before any code changes. The untouched starter is tagged `starter`.

## Decisions at a glance

| Decision | Chosen | Rejected alternative | Why |
| --- | --- | --- | --- |
| Resource name | `claims` | `purchases` | "Claim" is the business's word; no payment is taken, so "purchase" would mislead. |
| Where a claim is created and listed | Under its event: `/api/events/{eventId}/claims` | Under the ticket type (`/api/events/{eventId}/ticket-types/{id}/claims`) | That nests two levels deep and makes every claim URI long. One level matches the existing `/ticket-types`. |
| A claim's own address | `/api/claims/{claimId}` (read, cancel), plus `GET /api/claims` to find claims | Only nested under the event | Claim ids are unique on their own. A claim must stay findable after its event is deleted, even by a buyer who does not know its id. |
| Changing a claim | No update and no delete; cancelling only marks the claim `CANCELLED` | `PUT` and `DELETE` on claims | Editing or deleting a claim destroys the history the brief requires. |
| How to cancel | `POST /api/claims/{claimId}/cancellation` | `DELETE /api/claims/{claimId}`; `PATCH` with `{"status":"CANCELLED"}` | `DELETE` says the claim is gone, but it stays in the history and can still be read. `PATCH` would let a client set any status, including back to `CONFIRMED`, and needs checks on which changes are allowed. Posting a cancellation names the one action allowed, and repeating it changes nothing. |
| Retry safety | Required `Idempotency-Key` header; the saved response is replayed | Natural key (buyer + ticket type); client-chosen id with `PUT` | A buyer may legitimately claim the same ticket type twice, so no natural key exists. A header fits a create (`POST`) without changing the URI design. |
| Missing key | 400 | Key optional | An optional key lets a retry without one issue a duplicate. |
| Key lifetime | A successful claim keeps its key for as long as the claim exists; a key is released as soon as a request ends without a claim | Every key expires after a fixed time (24 or 6 hours) | A retry arriving after a key expired would create a second claim. Claims are kept anyway, so their keys cost nothing extra. |
| Key that never finishes | Removed by a scheduled job after 1 minute in progress | Removing it when it is next looked up | A claim takes milliseconds, so a minute means the request hung. Removing on lookup would give a read a side effect. |
| `ticketTypeId` not in this event | 422 | 404, 400 or 409 | 404 would say the URL is wrong, but the event in it exists. 400 is for a body that breaks a field rule, and this one passes them all. 409 is for a clash with current state that can clear, such as sold out, and this cannot. 422 (RFC 9110, "Unprocessable Content") means a well-formed request whose values cannot be acted on, which is exactly this case. |
| Concurrency | Reserve the key atomically, then lock the ticket type | One global lock; `AtomicInteger` on the count | A global lock makes claims on different ticket types wait for each other. An atomic count protects one number but not the key check, capacity check and save as one step. |
| Partial claims | All or nothing | Issue what is left | A buyer who asked for 3 and silently got 2 would dispute it. |
| Storage | In memory, like the starter | A database with `ON DELETE RESTRICT` | Restricting deletes would change the existing `DELETE` endpoint, and a database is a new dependency. |
| Error shape | The starter's `ApiError`, extended with optional `code` and `remaining` fields | `ProblemDetail` for new errors | One error shape for the whole API. Switching existing errors would break the existing tests. |

## Resource model

A claim keeps its own copy of everything needed to settle a dispute, because ticket types
and events can be changed (`PUT`) or deleted (`DELETE`) after the claim is made.

| Field | Meaning |
| --- | --- |
| `id` | Claim id, unique across all events |
| `eventId`, `eventName` | The event, and its name at the time of the claim |
| `ticketTypeId`, `ticketTypeName` | The ticket type, and its name at the time of the claim |
| `unitPrice`, `quantity`, `totalPrice` | Price per ticket at the time of the claim, number of tickets, and `unitPrice × quantity` |
| `buyerName` | The buyer's name, trimmed; no other buyer details are stored |
| `status` | `CONFIRMED` or `CANCELLED` |
| `claimedAt`, `cancelledAt` | When the claim was made, and when it was cancelled (`null` until then) |

Money is `BigDecimal`, like the starter's ticket prices, and every amount is in Ghana cedis
(GHS), the platform's only currency. Multiplying by a whole quantity needs no rounding.

Each claim also stores the `Idempotency-Key` it was created with. The key is not shown in
responses. Refused requests (400, 404, 409, 422) are not claims and are not stored.

## Endpoints

All existing endpoints stay exactly as they are. New endpoints:

| Method | Path | Success | Errors |
| --- | --- | --- | --- |
| POST | `/api/events/{eventId}/claims` | 201 + `Location: /api/claims/{id}` | 400, 404, 409, 422 |
| GET | `/api/events/{eventId}/claims` | 200, all claims for the event, cancelled included | 404 unknown event |
| GET | `/api/claims` | 200, all claims; `?buyerName=` narrows them to one buyer | – |
| GET | `/api/claims/{claimId}` | 200 | 404 unknown claim |
| POST | `/api/claims/{claimId}/cancellation` | 200, the cancelled claim | 404 unknown claim |
| GET | `/api/events/{eventId}/ticket-types/{id}/availability` | 200 | 404 unknown event or ticket type |

`buyerName` in the lookup is trimmed and matched ignoring letter case, so a buyer disputing
a purchase finds their claims without knowing an id, even after the event is deleted.

### Creating a claim

```http
POST /api/events/1/claims
Idempotency-Key: ama-claim-001
Content-Type: application/json

{ "ticketTypeId": 2, "quantity": 2, "buyerName": "Ama Mensah" }
```

The key here is kept short for readability; real clients send a freshly generated UUID.

| Field | Rule | When broken |
| --- | --- | --- |
| `Idempotency-Key` header | Present, not blank, at most 255 characters | 400 |
| `ticketTypeId` | Required; must be a ticket type of the event in the path | 400 if missing, 422 if not in this event |
| `quantity` | Required; at least 1, at most `frontline.claims.max-quantity` (default 100) | 400 with field detail |
| `buyerName` | Not blank, at most 100 characters; trimmed before use | 400 with field detail |

The maximum quantity is checked in the service, because annotation values are fixed at
compile time and cannot read configuration.

### Order of processing

1. Validate everything: the body, the `Idempotency-Key` header and the maximum quantity.
   Any failure is a 400, and no key is reserved.
2. Reserve the key (see Retry behaviour). A replay, 422 or 409 is answered here.
3. Look up the event (404 if unknown) and the ticket type (422 if not in this event).
4. Lock the ticket type. If a claim with this key was saved meanwhile, replay it; otherwise
   check capacity (409 if sold out).
5. Save the claim with its key, and answer 201.

Whatever happens after step 2, a `finally` block releases the key unless a claim was saved
or found, so no failure, expected or not, leaves a key stuck.

### Cancelling a claim

Cancelling sets `status` to `CANCELLED`, records `cancelledAt` and returns the tickets to
the ticket type. Cancelling an already cancelled claim changes nothing and returns the same
claim with 200, so it is safe to repeat and needs no `Idempotency-Key`. If the ticket type
was deleted meanwhile, the claim is still marked cancelled.

A cancelled claim keeps its key. A buyer who cancels and then wants tickets again must send
a new key; reusing the old one replays the original claim.

Cancellation is not in the brief. It is added deliberately because buyers change plans,
and without it a ticket that is no longer wanted can never be offered to someone else.

## Retry behaviour

A request is "the same" as the first when each field is equal, compared one by one, not as
a joined string: the event id from the path, `ticketTypeId`, `quantity` and the trimmed
`buyerName`, whose letter case must match.

| Situation | Response |
| --- | --- |
| New key | Processed normally |
| Same key, same request, first one made a claim | The original 201 is replayed with `Idempotent-Replayed: true`: same body, same `Location`, no new claim |
| Same key, different request | 422 `IDEMPOTENCY_KEY_REUSED`; nothing is issued |
| Same key, first request still being processed | 409 `REQUEST_IN_PROGRESS`; the client should retry shortly |
| Same key, first request ended without a claim (404, 409, 422 or an unexpected error) | The key was released, so the request is processed as new |
| Same key, first request hung for over 1 minute | The scheduled job removed the key, so the request is processed as new; if the hung request wakes up later, it finds that claim and replays it instead of claiming again |
| Request fails validation (400) | The key is never reserved; nothing is saved |

A key that made a claim is never released or expired, so a retry can never create a second
claim, however late it arrives.

Releasing the key when no claim was made differs deliberately from the IETF idempotency
draft, which repeats the first answer. Nothing was issued, so retrying is safe, and if the
organiser raises the capacity the buyer's retry can succeed.

A replay returns the response as it was first sent. If the claim was cancelled since, the
replayed body still shows `CONFIRMED`; the `Location` header leads to its current state.

## Concurrency

A claim is several steps that must act as one: check the key, check what is left, save the
claim.

1. The key is reserved with one atomic `putIfAbsent`. Only one request can win it; any
   other request with that key gets the replay, 422 or 409 described above. The key is
   reserved before the event and ticket type are looked up, so a successful claim is still
   replayed even if its ticket type is deleted before the retry arrives.
2. The winner takes the lock for its ticket type. Inside the lock it reads the ticket
   type's current capacity, price and name, adds up the tickets already claimed, checks
   `claimed + quantity <= capacity` and saves the claim. Before that, still inside the lock,
   it looks for a claim already saved with its key. Only a request that hung past the
   timeout can find one, because the clean-up freed its key and its retry claimed. A retry
   is the same request, so it waits on the same lock, and the second of the two replays the
   first instead of saving another claim.
3. Cancellation takes the same lock and reads the claim again inside it. However many
   cancel requests arrive at once, the claim is cancelled once, and every caller gets the
   same `cancelledAt`. Cancelling only lowers the claimed count, so it could never cause
   overselling; the lock is what makes a repeated cancel change nothing.

Claims on different ticket types never wait for each other. The claimed count is worked out
from the stored claims, so `TicketType` and its responses do not change.

The availability endpoint reads without the lock. Its numbers are a snapshot for display
and may be out of date a moment later; claiming always checks capacity again under the
lock, so a stale snapshot can never cause overselling.

## Sold out

When `claimed + quantity > capacity`, the claim is refused with 409:

```json
{
  "timestamp": "2026-12-19T18:05:12Z",
  "status": 409,
  "error": "Conflict",
  "message": "Only 1 ticket left for Early bird",
  "fields": {},
  "code": "SOLD_OUT",
  "remaining": 1
}
```

Remaining never goes below 0: if an organiser cuts capacity below what is already claimed,
existing claims are honoured and every new claim is refused.

## Errors

New errors use the existing `ApiError` shape (`timestamp`, `status`, `error`, `message`,
`fields`), with two new optional fields that are written only when they have a value, so
existing 400 and 404 bodies stay exactly as they are today:

- `code`: on 409 and 422, where one status has more than one meaning, so clients can act
  without reading the message text.
- `remaining`: on `SOLD_OUT` only.

| Status | `code` | When |
| --- | --- | --- |
| 400 | – | Missing or invalid `Idempotency-Key`; invalid body; one entry per field in `fields` |
| 404 | – | Unknown event, claim, or (for availability) ticket type |
| 409 | `SOLD_OUT` | Not enough tickets left; will not clear by retrying |
| 409 | `REQUEST_IN_PROGRESS` | Same key still being processed; clears by retrying |
| 422 | `TICKET_TYPE_NOT_IN_EVENT` | `ticketTypeId` is unknown or belongs to another event |
| 422 | `IDEMPOTENCY_KEY_REUSED` | Same key sent with a different request |

No catch-all handler is added: errors the starter leaves to Spring, such as malformed
JSON, keep Spring's default response.

## Ticket tiers

A tier such as Standard or VIP has its own capacity and price, which is exactly what a
ticket type already has. Tiers become ticket types of the event, side by side. Because
claims point at a ticket type and capacity is checked per ticket type, adding tiers needs
no change to claims. If tiers ever nest inside ticket types, claims would point at
whichever level owns capacity and price; the claim logic itself stays the same.

## Improvement beyond the brief: availability

`GET /api/events/{eventId}/ticket-types/{id}/availability` returns:

```json
{ "ticketTypeId": 2, "capacity": 50, "claimed": 49, "remaining": 1 }
```

Business value: the website can show "1 left" or "Sold out" before a buyer tries, so fewer
claims end in a 409. Organisers also see when a capacity cut leaves more tickets claimed
than available (`claimed` above `capacity`, `remaining` 0).

## Configuration

| Property | Default | Meaning |
| --- | --- | --- |
| `frontline.claims.max-quantity` | `100` | Most tickets in one claim |
| `frontline.idempotency.in-progress-timeout` | `1m` | How long a key may stay in progress before it is removed |
| `frontline.idempotency.cleanup-interval` | `30s` | How often the scheduled job looks for such keys |

Every property has a default, so the existing tests start the application unchanged.

## What must not change

- Every existing endpoint, DTO and response, including the `ApiError` 400 and 404 bodies.
- The existing tests, which must stay green and are not edited.
- The sample data: no events or ticket types are added, so new ids and counts stay the same.

## Test plan

Hand-computed expected values; every test starts from the starter's sample data.

| Area | Tests |
| --- | --- |
| Create | 201 with the snapshot and `Location: /api/claims/{id}`; 400 for each invalid field, a missing, blank or over-long key, and quantity above the maximum; 404 unknown event; 422 for an unknown `ticketTypeId` and for one from another event |
| Read | One claim by id; 404 unknown id; the event's list; all claims; `?buyerName=` ignoring case and spaces; a claim still found after its event is deleted |
| Capacity | The last ticket succeeds; one more is 409 `SOLD_OUT` with `remaining`; all or nothing; a capacity cut below the number already claimed leaves those claims valid and refuses new ones |
| Retry | The same request twice gives one claim, the same body and `Location`, and `Idempotent-Replayed: true`; the same key with a different request is 422; a key is released after a sold out, so a retry succeeds once capacity is raised |
| Concurrency | N threads with the same key give exactly one claim; N threads with different keys and capacity K give exactly K claims; a cancel racing a claim leaves the claimed count correct |
| Key expiry | With an injected clock: an in-progress key is kept before 1 minute and removed after it; a key that made a claim is never removed; a request that hung past the timeout and wakes after its retry claimed replays that claim |
| Cancellation | Tickets return to the ticket type; cancelling twice changes nothing; 404 unknown claim; cancelling after the ticket type is deleted; a replay after cancelling shows `CONFIRMED` |
| Availability | Correct numbers before and after claims and cancellations; `remaining` 0 when oversold; 404 unknown event or ticket type |
| Unchanged behaviour | A 404 body has no `code` or `remaining` key; the 12 existing tests stay green |

## Limitations

- Everything is in memory: a restart forgets all claims and keys, as it already forgets
  events and ticket types.
- Locks and keys live inside one running copy of the application. Several copies behind a
  load balancer would need a shared database to enforce capacity and retry safety.
- Keys are global, so clients must generate unique values, such as UUIDs.
- There is no authentication, so anyone can list every claim and see buyer names. Role-based
  access would limit `GET /api/claims` to event owners and staff.
- Claim lists have no paging; they grow with every claim.
- Keys of successful claims are kept as long as the claims, so the key store grows with
  them.
- A hung request blocks its key for up to the timeout plus one cleanup interval (90 seconds
  by default).
- Lock objects for deleted ticket types stay in memory. They are a few bytes each and are
  never used again.
