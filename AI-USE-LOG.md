# AI use log

**Tool:** Claude Code (Anthropic's Claude, Opus model) in the Claude desktop app.

## Decisions I made

| Question | My decision | What I rejected, and why |
| --- | --- | --- |
| Can a claim be cancelled? | Yes, as `POST /api/claims/{id}/cancellation` | The first suggestion left it out; a buyer must be able to give tickets back so they can be sold again |
| How are unfinished keys removed? | A scheduled job | Removing them on the next lookup: a method should do one thing, and a lookup should not change data |
| How many tickets per claim? | 1 to 100, configurable, all or nothing | Issuing what is left: a buyer who asked for 3 and got 2 would dispute it |
| What is stored about the buyer? | The name only | More personal data than the brief needs |
| How is overselling prevented? | One lock per ticket type | One global lock, which makes unrelated ticket types wait |
| Who can list all claims? | Everyone, for now, via `GET /api/claims` | Event owners need every claim; with no authentication yet, role-based access is a listed limitation |
| Can capacity be cut below what is claimed? | Yes; existing claims are honoured | Refusing the `PUT` would change an existing endpoint |
| Error body | The starter's `ApiError`, with `code` and `remaining` only when set | `ProblemDetail`, which would break the existing tests |
| Improvement beyond the brief | The availability endpoint | A `Retry-After` header on the in-progress 409, which only helps the rare retry that arrives mid-claim; a per-buyer limit, which a buyer known only by name can get round by changing the name |
| Keys after a cancel | Kept; buying again needs a new key | Deleting it, which would let an old retry create a new claim |
| Committing | Hold every commit until the reviewer replies, one patch file per step | Committing as I went, before the design feedback was settled |
