# Journal, restart and failure handling

**Status: planned, phase 6.** Storage is undecided: [ADR 0003](../decisions/0003-event-journal.md). Until then every restart begins with an empty cache and relies on the venue.

## The event journal

An append-only record of every message that changes trading state. It has two uses: rebuilding the cache after a restart, and feeding services outside the core.

```mermaid
flowchart LR
    bus((Message bus)) -->|tap, before handlers| encode[Encode with SBE]
    encode --> journal[(Journal)]
    journal -->|replay at start| cache[(Cache)]
    journal --> reporting[Reporting and PnL]
    journal --> monitoring[Risk monitoring]
    journal --> dashboard[API and dashboard]
```

| Recorded | Not recorded |
| --- | --- |
| Order commands | Streamed market data (it belongs in the Parquet catalog) |
| Order, position and account events | Log lines |
| Raw venue reports, before reconciliation | Anything that can be calculated from the rest |
| Time events; start and end of each run | |

- The tap sees a message **before** any handler reacts to it.
- Each entry has a sequence number. Replay follows that number, never timestamps.
- One message can cross the bus more than once, so entries are deduplicated by message ID.

## Restarting

```mermaid
sequenceDiagram
    participant J as Journal
    participant C as Cache
    participant V as Venue
    participant S as Strategies
    J->>C: load the latest snapshot
    J->>C: apply later entries in sequence order
    V->>C: reconcile orders, fills and positions
    C->>S: start strategies
```

- **Replay only restores state.** It does not run strategies, send orders or publish to the bus.
- **Reconciliation always follows,** because the venue kept trading while we were down.
- **A gap in the sequence stops the restart.** Never start on a journal that is known to be incomplete.

The plan here goes further than NautilusTrader. Its live restart still uses saved cache state plus reconciliation, and its event store does not become the restart path until it covers every message that affects state. We need the same proof of coverage first.

## What the journal does not guarantee

If the process dies just after sending an order, the venue may have the order while the journal has no record of it. Upstream has the same gap. Reconciliation covers it, provided the venue reports the order.

Waiting for each write to reach the disk before sending would close the gap, at the cost of a disk sync on every order. [Question 7](open-questions.md) covers this choice.

## Failures

**Status: proposed.** Upstream is *crash-only*: when an internal rule is broken it aborts the process, and a supervisor restarts it. Continuing could mean trading on wrong state.

| Failure | Response |
| --- | --- |
| Bad input, such as an invalid order | Exception to the caller. Nothing changes |
| A venue rejects an order | A normal event |
| Lost connection | The adapter reconnects, then reconciles |
| A strategy handler throws | Logged, and the run continues. An `Error` ends the run ([`kernel.md`](../specs/kernel.md#settled-before-step-7c)) |
| An engine rule is broken, such as time moving backwards | Stop the process; the supervisor restarts it |
| The journal cannot be written | Stop taking new risk, then stop the node |

The last row is deliberately stricter than upstream, where capture stops but trading continues unrecorded.

**After any crash, orders can still be live at the venue.** The restart must reconcile before anything trades.

## Sources

- NautilusTrader: [Event sourcing](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/event_sourcing.md), [Architecture, crash-only design](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/architecture.md#crash-only-design)
