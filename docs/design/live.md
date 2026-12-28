# Live trading

**Status: planned, phase 5.** No spec yet. The queue follows [ADR 0001](../decisions/0001-inbound-queue.md), which is still Proposed.

## The live node

`puma-live` owns the engine thread, the inbound queue and the start and stop sequence. `puma-boot` wraps it with Spring Boot for config, health checks and metrics only. No Spring code runs on the engine thread.

### Starting

```mermaid
flowchart TD
    build[Build the node from config] --> restore[Restore saved state, if any]
    restore --> data[Connect data client and load instruments]
    data --> exec[Connect execution client]
    exec --> reconcile[Reconcile with the venue]
    reconcile --> ok{State matches?}
    ok -->|no| abort[Stop: strategies never start]
    ok -->|yes| portfolio[Initialize the portfolio]
    portfolio --> strategies[Start strategies]
    strategies --> run[Run]
```

**Strategies start last.** They must never trade on a position that does not match the venue's.

### Stopping

1. Stop the strategies. A strategy may cancel orders or close positions in `onStop`.
2. Keep processing events for a grace period (10 seconds upstream), so results can arrive.
3. Record any order whose result is still unknown, and report it as an error.
4. Disconnect, then stop the engine thread.

A clean shutdown does not prove the account is flat. If that matters, check at the venue.

## The inbound queue

Adapters and the timer thread publish into an LMAX Disruptor ring. The engine thread is the only consumer.

| Topic | Design |
| --- | --- |
| Backtest | No queue |
| Slots | Preallocated and reused. The engine thread must copy anything it keeps before releasing the slot |
| Full ring | The producer waits and the wait is logged. **Events are never dropped silently** |
| Dependency | The Disruptor belongs to `puma-live` only |

**A single ring has a weakness.** It is strictly first in, first out, so a burst of market data delays a fill queued behind it. Upstream avoids this with separate channels, polled in priority order: time and system, execution events, execution commands, external messages, then data. [Question 2](open-questions.md) proposes two rings.

## The Deribit adapter

```mermaid
flowchart LR
    ws[WebSocket session] --> parse[Parse JSON-RPC]
    parse --> book[Book sync and gap check]
    book --> queue[[Inbound queue]]
    parse --> queue
    http[HTTP client] --> parse
    commands[Order commands] --> limiter[Rate limiter] --> ws
```

| Part | Job |
| --- | --- |
| Session | Connect, authenticate, heartbeat, reconnect, then resubscribe |
| Parser | Venue JSON to domain types, converting to fixed-point here |
| Book sync | Detect a sequence gap, then fetch a fresh snapshot |
| Rate limiter | Stay within Deribit's credit limits |
| Execution client | Send orders; turn results into order events |

- The adapter **never touches engine state**. It keeps only what it needs for the connection.
- A reconnect can lose messages, so it must trigger a check of open orders.
- Raw WebSocket sessions are recorded. Replaying one must give identical events, which makes the adapter testable offline.

## Reconciliation

Reconciliation compares our state with the venue's and corrects ours. It is needed after a restart or disconnect, or when an order's result is unknown.

| When | What it checks |
| --- | --- |
| Startup | Orders, then fills, then positions, before strategies start |
| While running | Orders in flight too long, open orders, and positions |

Rules taken from upstream:

- **The venue is right about orders, fills and explicit positions.**
- **A missing position report does not mean flat.** At startup it means unknown.
- **Work in order:** orders, fills, positions. Each step relies on the one before.
- **Generated IDs are deterministic,** so reconciling twice does not count a fill twice.
- **Orders placed outside the engine** are brought in as external orders.

## Differences from a backtest

- Events from separate connections can arrive in different orders, so timestamps do not define one global order.
- An order's outcome can be unknown.
- Under load, callbacks can fall behind, so the cache may be further ahead of an event than it would be in a backtest.

## Sources

- NautilusTrader: [Live trading](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/live.md), [Adapters](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/adapters.md), [Reconciliation](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/execution/reconciliation.md)
