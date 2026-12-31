# Runtime: clock, bus, cache and components

The shared services every engine and strategy uses. All of them live on the engine thread.

## Clock

**Status: built.** Exact behaviour: [`clock.md`](../specs/clock.md).

Time comes only from a `Clock`. Nothing else in the core may read the system time, and `DeterminismTest` fails the build if it does.

| | `TestClock` (backtest) | `LiveClock` (live) |
| --- | --- | --- |
| Time moves | When the engine calls `advanceTime` | With the system clock, but never backwards |
| Timers fire | `advanceTime` returns the due events in order | A scheduler thread sends a time event |
| Handlers run | On the engine thread | On the engine thread |

In live, the scheduler decides only *when* to wake up. It never runs a strategy's code.

## Message bus

**Status: built.** Exact behaviour: [`msgbus.md`](../specs/msgbus.md).

| Style | Used for | Example |
| --- | --- | --- |
| Publish and subscribe | Telling anyone who is interested | A quote on `data.quotes.DERIBIT.BTC-PERPETUAL` |
| Point to point | Sending to one known receiver | `SubmitOrder` to `RiskEngine.execute` |
| Request and response | Asking for data | Historical bars, matched by correlation ID |

- Topics are strings. Subscribers may use `*` (any run of characters) and `?` (one character).
- Subscribers to a topic run in a fixed order: higher priority first, then pattern, then handler ID. The order never depends on hash codes or on who subscribed first.
- Each message type has its own channel, so a quote handler subscribed to `data.*` never receives a trade.
- A **tap** sees each message before any handler does. The event journal and the determinism test both use it.

The bus calls subscribers **synchronously**: `publish` returns after every handler has run.

## The order handlers run in

**Status: queue built, off by default.** The backtest and live runtimes will turn it on (phases 4 and 5). Exact rules: [`kernel.md`](../specs/kernel.md#queued-callbacks).

Synchronous delivery causes a problem when a handler publishes something itself. Suppose event A goes to S1 and S2, and S1 responds by publishing B, which both also receive:

| | Order S2 sees |
| --- | --- |
| Synchronous | B, then A. The effect arrives before its cause |
| Queued | A, then B |

During a run, NautilusTrader **queues** the callbacks of actors, strategies and execution algorithms, and delivers them once the operation that published them has finished. This applies to Rust and Python strategies, in both backtest and live runs.

| Rule | Meaning |
| --- | --- |
| Publication order | Callbacks run in the order their events were published |
| Cause before effect | Everyone sees A before anyone sees B |
| No nesting | One handler finishes before the next starts |
| Running components only | A component must be running when the event arrives *and* when it is delivered |

Engines still handle bus messages synchronously. Only the callbacks into user code are queued.

This decides which order a strategy sends first, so it can change fills. Matching it is part of parity.

The Java version, `CallbackQueue`, is one queue of pending callbacks, ordered by publication and then arrival. The backtest loop and the live node will drain it at fixed points. It needs none of the machinery upstream has for Rust borrows.

## What a handler may assume

These are upstream's rules, and they hold while callbacks are queued:

- **The cache is never behind the event.** Engines update it before publishing.
- **The cache may be ahead of the event.** An order can be accepted and filled in one step, so `onOrderAccepted` can find it already filled.
- **Use the event for what happened, and the cache for what to do next.** A running total must add the quantity in the fill event, not re-read the order.

## Cache

**Status: built.** Exact behaviour: [`cache.md`](../specs/cache.md).

The engine's in-memory state. It is not a speed-up in front of a database, and nothing expires from it on a timer.

| Data | Kept as |
| --- | --- |
| Instruments, currencies | Latest definition by ID or code |
| Quotes, trades, mark and index prices, funding rates, bars | Newest first, up to a fixed count (10,000 by default); the oldest drops off |
| Orders and positions | By ID, with indexes by venue, instrument, strategy, account and status |
| Accounts | Planned, phase 3 |
| Order books | Planned, phase 4 |

- `Cache` can write; `CacheView` is its read-only interface, and the one `ComponentBase` gives components.
- `CacheView` returns the **live** `Order` and `Position` objects, so one a strategy keeps goes on updating. Both types are read-only: only the engine and the cache use `MutableOrder` and `MutablePosition`, which can change them ([`kernel.md`](../specs/kernel.md#read-only-orders-and-positions)).
- List queries come back sorted, so hash order never reaches output.

## Components

**Status: built.** Exact behaviour: [`kernel.md`](../specs/kernel.md).

Actors and strategies share one lifecycle, with allowed moves held in a table. The main path:

```mermaid
stateDiagram-v2
    [*] --> PRE_INITIALIZED
    PRE_INITIALIZED --> READY: initialize
    READY --> STARTING: start
    STARTING --> RUNNING
    RUNNING --> STOPPING: stop
    STOPPING --> STOPPED
    STOPPED --> RESUMING: resume
    RESUMING --> RUNNING
    STOPPED --> RESETTING: reset
    RESETTING --> READY
    STOPPED --> DISPOSING: dispose
    DISPOSING --> DISPOSED
    RUNNING --> DEGRADING: degrade
    DEGRADING --> DEGRADED
    RUNNING --> FAULTING: fault
    FAULTING --> FAULTED
    DISPOSED --> [*]
```

- The in-between states, such as `STARTING`, cover the call to the component's own hook, such as `onStart`.
- If a hook throws, the component stays in the in-between state. `dispose` is the exception: it moves to `FAULTED`, so the component can still be removed.
- `ComponentRegistry` holds a trader's components by ID and drives their lifecycle. It refuses a call on a component whose previous call is still running.
- Each component logs through its own `ComponentLogger`, which takes its timestamps from the component's clock.
- Only running components receive data and events in their hooks.
- A strategy restores its order ID counts from the cache at every start, before `onStart`, so it never uses an ID twice.

## Performance

Measured on the development machine (Apple silicon, Java 25). The specs hold the full tables.

| Operation | Time | Allocation |
| --- | --- | --- |
| Publish a quote to 1 subscriber | 4.5 ns | 0 B |
| Publish a quote to 10 subscribers | 16.4 ns | 0 B |
| Add a quote to a full history | 6.3 ns | 0 B |
| Read the latest quote | 4.6 ns | 0 B |

These are for single operations in a tight loop, not end-to-end latency.

## Sources

- NautilusTrader: [Callback queueing](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/callback_queueing.md), [Callback dispatch contract](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/developer_guide/callback_dispatch.md), [Message bus](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/message_bus.md), [Cache](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/cache.md)
