# Architecture

PumaTrader is a trading engine: strategies receive market data, send orders, and the engine tracks the resulting orders, positions and PnL. The same strategy and engine code runs in a backtest and live.

Its behaviour comes from NautilusTrader's Rust engine. Its structure is Java.

## Goals, in order

1. **Match NautilusTrader.** The same strategy on the same data gives the same fills, timestamps, commissions and PnL.
2. **Be repeatable.** The same input always gives the same event sequence.
3. **Trade safely live.** Never lose track of an order, and never guess what a venue did.
4. **Be fast enough.** Market data paths avoid allocation. Speed never outranks the three goals above.

The first scope is Deribit perpetuals, futures and options, four order types, and L1 and L2 books.

## The central idea: one engine thread

One thread owns all trading state: orders, positions, accounts, risk state and the cache. Nothing else reads or writes it.

```mermaid
flowchart LR
    venue[(Deribit)]
    subgraph process[One JVM process]
        adapter["Adapter<br/>virtual threads"]
        queue[["Inbound queue<br/>Disruptor"]]
        timers["Timer scheduler<br/>thread"]
        subgraph engine[Engine thread]
            data[Data engine]
            bus((Message bus))
            strategies["Strategies<br/>Java and Python"]
            risk[Risk engine]
            exec[Execution engine]
            portfolio[Portfolio]
            cache[(Cache)]
        end
        journal[(Event journal)]
    end
    venue <--> adapter
    adapter -->|parsed events| queue
    timers -->|time events| queue
    queue --> data
    queue --> exec
    data --> cache
    data --> bus
    bus --> strategies
    strategies -->|orders| risk
    risk --> exec
    exec --> cache
    exec --> bus
    bus --> portfolio
    exec -->|commands| adapter
    bus -.->|tap| journal
```

Why one thread:

- **No locks.** State has one owner, so there are no races or partly updated views.
- **Repeatable order.** Events are applied one after another, which is what makes a backtest reproducible and comparable with NautilusTrader.
- **Low latency.** Strategy to risk to execution is a method call, not a network hop.

The cost is that a slow handler delays everything. Handlers must not block, and network I/O never runs on this thread.

This also rules out splitting the engines into services. Services such as reporting and dashboards sit outside the process: they read the event journal and send commands back only through the core's command API.

## Threads

| Thread | Does | May touch engine state |
| --- | --- | --- |
| Engine thread | Runs every engine, the bus, the cache and all strategies | Yes, and it is the only one |
| Virtual threads, in adapters | WebSocket and HTTP, parsing venue messages | No. They publish immutable events to the queue |
| Timer scheduler (live only) | Wakes when a timer is due | No. It sends a time event |
| Logging and journal writers | Write to disk | No |

A backtest has no queue, no adapter threads and no timer thread. The data iterator calls the engine directly.

## Modules

```mermaid
flowchart BT
    core[puma-core]
    model[puma-model] --> core
    common[puma-common] --> model
    data[puma-data] --> common
    execution[puma-execution] --> common
    risk[puma-risk] --> common
    portfolio[puma-portfolio] --> common
    persistence[puma-persistence] --> common
    trading[puma-trading] --> data
    trading --> execution
    trading --> risk
    trading --> portfolio
    python[puma-python] --> trading
    backtest[puma-backtest] --> trading
    backtest --> persistence
    live[puma-live] --> trading
    live --> persistence
    deribit[puma-adapter-deribit] --> live
    boot[puma-boot] --> deribit
    boot --> python
    boot --> live
```

An arrow means "depends on". `ModuleLayeringTest` enforces the graph. `puma-testkit` is left out: its main code may use only `common`, `model` and `core`, while its tests see every module.

| Module | Holds | Status |
| --- | --- | --- |
| `puma-core` | `Decimal`, `UnixNanos`, `UUID4`, `Check`, clocks and timers | Built |
| `puma-model` | Value types, instruments, orders, positions, events, market data. No order book yet | Built, except books |
| `puma-common` | Message bus, cache, component lifecycle, logging, actors, order factory | Built |
| `puma-trading` | `Strategy` | Built, except GTD timers and market exit (phase 2) |
| `puma-python` | Jep host and the `pumatrader` Python package | Planned, phase 2 |
| `puma-data`, `puma-execution`, `puma-risk`, `puma-portfolio` | The engines | Planned, phase 3 |
| `puma-backtest`, `puma-persistence` | Backtest loop; Parquet catalog, then the journal in phase 6 | Planned, phase 4 |
| `puma-live`, `puma-adapter-deribit`, `puma-boot` | Live node; Deribit; Spring Boot wrapper | Planned, phase 5 |

The module graph has three gaps to settle before phases 3 and 4. See [open questions](open-questions.md) 3, 4 and 5.

## Life of a quote

```mermaid
sequenceDiagram
    participant A as Deribit adapter
    participant Q as Inbound queue
    participant D as Data engine
    participant C as Cache
    participant B as Message bus
    participant S as Strategy
    A->>Q: QuoteTick
    Q->>D: process on the engine thread
    D->>C: addQuote
    D->>B: publishQuote
    B->>S: onQuoteTick
```

The cache is updated **before** the quote is published, so a strategy that reads the cache never sees an older quote than the one it was given. It can see a newer one; see [handler rules](runtime.md#what-a-handler-may-assume).

In a backtest the data iterator replaces the first two steps, and the simulated exchange sees each quote before strategies do. See [`backtest.md`](backtest.md).

## Life of an order

```mermaid
sequenceDiagram
    participant S as Strategy
    participant R as Risk engine
    participant E as Execution engine
    participant X as Execution client
    participant V as Venue
    S->>R: SubmitOrder
    alt a check fails
        R-->>S: OrderDenied
    else checks pass
        R->>E: SubmitOrder
        E->>X: submit
        X-->>E: OrderSubmitted
        X->>V: place order
        V-->>X: accepted
        X-->>E: OrderAccepted
        V-->>X: fill
        X-->>E: OrderFilled
        E->>E: update order and position in the cache
        E-->>S: OrderFilled, then the position event
    end
```

In a backtest the execution client and venue are the simulated exchange. See [`execution.md`](execution.md).

## Representing data

| Kind | Java type | Why |
| --- | --- | --- |
| Prices, quantities, money | `long` raw value with up to 9 decimals | Exact and fast ([ADR 0002](../decisions/0002-fixed-point-precision.md)) |
| Average prices, notional, PnL | `Decimal`, matching `rust_decimal` digit for digit | Needed for exact parity ([ADR 0004](../decisions/0004-decimal-type.md)) |
| Timestamps | `long` nanoseconds since 1970 | Same as upstream, no allocation |
| Events and market data | Immutable records | Safe to hand between threads |
| Orders, positions, books | Mutable objects owned by the engine thread | They change with every event |

`double` appears only at the edges: parsing, display and the Python boundary. The one exception is the `Position.realizedReturn` reporting ratio.

## What differs from NautilusTrader

| Area | NautilusTrader | PumaTrader | Reason |
| --- | --- | --- | --- |
| Shared state | `Rc<RefCell<…>>`, borrow checks at run time | One owner; others get a read-only interface | One thread needs no borrow checks |
| Bus and registries | Thread-local | Objects passed to components | Explicit, and testable in isolation |
| Bus routing | A typed path and an `Any` path | One structure with a channel per message type | Same isolation, one implementation |
| Handler IDs | Can be generated at random | Always explicit | Ties are broken the same way every run |
| Event IDs | Random UUIDs | Drawn from a seeded generator | Repeatable logs |
| Query results | Some in hash-map order | Always sorted | Repeatable output |
| Live channels | Seven unbounded channels, polled by priority | One bounded Disruptor ring | Proposed; see [question 2](open-questions.md) |
| Precision | 16 decimals in the Python wheel | 9 decimals | Covers Deribit; compare values, not raw integers |
| Python | PyO3 bindings | Jep, inside the JVM | Same idea: direct calls on the engine thread |

## Sources

- NautilusTrader: [Architecture](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/architecture.md)
- PumaTrader: `CLAUDE.md`, [`model.md`](../specs/model.md), [`kernel.md`](../specs/kernel.md), [ADR 0001](../decisions/0001-inbound-queue.md)
