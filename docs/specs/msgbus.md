# Spec: message bus

Phase 2, step 4. Module: `puma-common`, package `io.pumatrader.common.msgbus`.
Upstream: `crates/common/src/msgbus/` at `3bc9d273` (12,950 lines). This spec refines the bus section of [`kernel.md`](kernel.md).

## Rust sources

| Source | Lines | Port |
| --- | --- | --- |
| `core.rs` | 1,821 | `MessageBus` state, subscriptions, delivery order, counters, response handlers |
| `api.rs` | 4,985 | publish, subscribe, send, register, response; the typed wrappers; the bus tap |
| `matching.rs` | 205 | `is_matching`: the greedy backtracking wildcard match |
| `mstr.rs` | 473 | `Topic`, `Pattern`, `Endpoint` and their validation |
| `typed_router.rs` | 864 | `TopicRouter`: subscriptions and the matching cache for one message type |
| `typed_handler.rs` | 580 | `Handler`, handler IDs |
| `typed_endpoints.rs` | 548 | `EndpointMap`: endpoints for one message type |
| `switchboard.rs` | 1,349 | topic and endpoint names (the ones in scope, below) |
| `mod.rs` | 299 | `BusTap` |
| `message.rs`, `backing.rs`, `config.rs`, `external/` | | out of scope: external backing (phase 6) |

## Behaviour

### Names

- A **topic** is a non-empty string with no whitespace-only value and no `*` or `?`. An **endpoint** follows the same rules. Invalid values throw `IllegalArgumentException` with upstream's messages: the `check_valid_string_utf8` messages, then "Topic \`value\` contained invalid characters, was {value}" (or "Endpoint …").
- A **pattern** may contain `*` (any run of bytes, including none) and `?` (exactly one byte). Any string is a pattern. `Pattern.checked` also rejects empty and whitespace-only values. A topic converts to a pattern with the same value.
- Matching is upstream's greedy backtracking over the **UTF-8 bytes** of the topic and pattern. There is no `[seq]` syntax. An exact pattern only matches an equal topic.

### Handlers

- A `Handler<T>` has an **ID** (a string) and `handle(T)`. Two handlers are equal when their IDs are equal.
- Upstream generates an ID for an anonymous closure from its pointer and a random UUID. The ID decides delivery order on ties, so a generated ID would make the order random. **Every Java handler has an explicit ID** (`Handler.of(id, consumer)`). Engines and actors already pass explicit IDs upstream.

### Publish and subscribe

- `subscribe(pattern, handler, priority)` (priority defaults to 0). Subscribing the same pattern and handler ID again is a no-op, even with a different priority.
- `unsubscribe(pattern, handler)` removes only that pattern's subscription. The handler's other patterns stay.
- `publish(topic, message)` delivers to every subscription whose pattern matches the topic, in **delivery order**: higher priority first, then pattern, then handler ID. Patterns and IDs are compared by their UTF-8 bytes, as Rust compares `str`. The order is a pure function of the subscriptions, never of hash codes or registration time.
- The matching subscriptions for a topic are cached. Any subscribe or unsubscribe updates the cache, so a late subscription (exact or wildcard) receives the next publish on every topic it matches, including topics already cached.
- A publish takes the handler list before dispatching. A handler may publish, send, subscribe or unsubscribe. Changes it makes apply from the next publish, and a nested publish does not disturb the outer one.
- `hasSubscribers(topic)`, `subscriptionsCount(topic)`, `isSubscribed(pattern, handler)`, `patterns()`, `subscriptions()` and `handlerIds()` answer from the subscriptions. The lists come in delivery order (upstream's typed router does this; its `Any` path iterates a hash set, which Java must not do).

### Message types: one structure, a channel per type

Upstream has two routing paths: a `TopicRouter<T>` per built-in type (`subscribe_quotes`, `publish_quote`) and an `Any` path for everything else. They are separate, so a quote handler on `data.*` never receives a trade published on a matching topic (upstream's `test_typed_routing_isolation`), and a message published on one path never reaches subscribers of the other.

`kernel.md` planned one routing structure for both. A single untyped structure would hand a `Bar` to a `Handler<QuoteTick>` subscribed to `data.*`, which is a `ClassCastException` in Java and a behaviour change from upstream. So the Java bus keeps **one routing structure keyed by channel**: every subscription and every publish names a channel, the message class (`QuoteTick.class`, `OrderEvent.class`, ...), and a publish reaches only the subscriptions of its own channel. The untyped `subscribe` and `publish` use the `Object` channel, which is upstream's `Any` path. The typed methods (`subscribeQuotes`, `publishQuote`, ...) are one-line wrappers that fix the channel. This keeps upstream's isolation and delivery exactly, with one implementation instead of one router per type.

Typed channels in step 4: `QuoteTick`, `TradeTick`, `Bar`, `MarkPriceUpdate`, `IndexPriceUpdate`, `FundingRateUpdate`, `Instrument`, `OrderEvent`, `PositionEvent`. Later steps add their own types (account state, orders, positions, book data, commands, reports) in one line each.

### Point to point

- `registerEndpoint(endpoint, handler)` replaces any handler already there. `deregisterEndpoint(endpoint)` removes it. `send(endpoint, message)` calls the handler. Endpoints also have a channel per message type, as upstream's `EndpointMap<T>`, plus the `Object` channel.
- A send to an endpoint with no handler does nothing and does not count. Upstream logs an error; logging arrives in step 6.
- `endpoints()` lists the registered endpoints (untyped channel) in registration order, as upstream's `IndexMap`.

### Request and response

- `registerResponseHandler(correlationId, handler)` throws `IllegalArgumentException` "Correlation ID <{id}> already has a registered handler" if one is registered.
- `sendResponse(correlationId, response, completed)` runs the handler. A completed response removes the handler first (it is taken once). A partial response leaves it. A response with no handler does nothing. Every response counts. A handler may register a new handler for the same correlation ID.
- Upstream's responses are `DataResponseEnvelope`s. The data response types come with the data engine (phase 3); step 4 ports the mechanism with a generic response.

### Counters

`sentCount` (sends that found a handler), `pubCount` (every publish), `reqCount` (requests: sends marked as requests that found a handler), `resCount` (every response). `dispose()` clears every subscription, endpoint and response handler, and resets the counters.

### Bus tap

- A `BusTap` sees every publish (`onPublish(topic, message)`), send (`onSend(endpoint, message)`) and response (`onResponse(correlationId, message)`) **before** any handler does, so the durable record exists before anything reacts. A send is tapped even when no endpoint is registered, as upstream.
- `setTap` replaces the tap and `clearTap` removes it. Changing the tap during a dispatch is allowed and applies from the next message.
- The event journal (phase 6) and the determinism log (step 9) are taps.
- Time events: `dispatchTimeEvent(TimeEventHandler)` taps the event on `clock.time_event` and then runs the callback. It ports upstream's `TimeEventHandler::run`, which `puma-core` cannot do because it cannot depend on the bus. This is where step 3's skipped tap test is ported.

### Switchboard (names)

`Switchboard`, owned by the bus, builds and caches names (lookups only, never iterated):

- Data topics: `data.quotes.{venue}.{symbol}`, `data.trades.{venue}.{symbol}`, `data.bars.{barType}`, `data.mark_prices.…`, `data.index_prices.…`, `data.funding_rates.…`, `data.instrument.{venue}.{symbol}`, `data.instrument.{venue}` and the pattern `data.instrument.{venue}.*`, `data.status.…`, `data.close.…`.
- Event topics: `events.order.{strategyId}`, `events.position.{strategyId}`, the per-instrument order event topics (`events.order_filled.{instrumentId}`, and the others in `switchboard.rs`), `events.risk`, `snapshots.order.{clientOrderId}`, `snapshots.position.{positionId}`.
- System topics: `clock.time_event`, `data.response`, `commands.system.shutdown`.
- Endpoints: `DataEngine.execute`, `.queue_execute`, `.process`, `.process_data`, `.response`; `ExecEngine.execute`, `.queue_execute`, `.process`, `.reconcile_execution_report`; `RiskEngine.execute`, `.queue_execute`, `.process`; `OrderEmulator.execute`; `Portfolio.update_account`, `Portfolio.update_order`.
- Later phases add their own: book topics and patterns (phase 4), reconciliation and connection-state topics (phase 5), pipeline and custom data topics (phase 6), option greeks and chains (phase 7), signals (phase 8).

### Publications and queued callbacks

Each publish, response and time event is one publication (upstream's `PublicationScope`), covering the tap and every handler it reaches. A send opens none. The bus holds the kernel's `CallbackQueue` (`callbacks()`), which runs queued callbacks in the order of their publications ([`kernel.md`](kernel.md#queued-callbacks)). Handlers on the bus still run at once; only actors and strategies queue what they receive. While the queue is off, the bus numbers nothing and a publish allocates nothing.

### Threads

The bus is owned by the kernel and passed to components, not held in a thread-local. It has no locks. The first call binds it to its thread, and a Java `assert` checks the thread on every call after that (assertions are on in tests).

### Out of scope

- External backing, codecs, `BusMessage`, streaming types and type filters (phase 6).
- Python handlers (step 8).
- The DeFi channels, and the option-chain owner handlers (phase 7).

## Java shape

- `MessageBus` (final): `TraderId`, instance ID, name, the routing structure, the endpoints, the response handlers, the counters, the tap and the switchboard.
- `Topic`, `Pattern`, `Endpoint`: final value classes (equal by value) that validate on construction and keep the UTF-8 bytes for matching. They are built once, by the switchboard or the subscriber, so publishing allocates nothing.
- `Handler<T>` (interface: `id()`, `handle(T)`), with `Handler.of(id, consumer)`. Every handler has an explicit ID (decided 2026-12-27).
- `Subscription` (record: pattern, handler, priority) with the delivery-order comparator.
- `Matching` (`isMatching(byte[] topic, byte[] pattern)`).
- `BusTap` (interface), `Switchboard` (final).
- The routing structure for each channel holds the subscriptions in a sorted set and a topic-to-handler-array cache. A publish looks up the array and loops over it, with no allocation.

## Upstream tests to port

Counted by test function; an `rstest` with cases is one test.

| File | Tests | Ported (test class) | Skipped |
| --- | --- | --- | --- |
| `matching.rs` | 4 | all 4 (`MatchingTest`). The random regex comparison uses a seeded Java generator, as Rust's `StdRng` sequence cannot be reproduced. | |
| `mstr.rs` | 18 tests, 7 properties | the validation, exact-error, conversion and round-trip tests and the 5 wildcard and round-trip properties (`NamesTest`) | `from_impls_equivalent`, `deref_to_ustr`, `prop_from_impls_consistent` (Rust conversions) |
| `core.rs` | 37 | the 28 `test_*` tests (`MessageBusTest`, `RouterTest` for the ordering laws); `subscription_model_fuzz_testing` with 50,000 operations, plus a jqwik property over seeds (`MessageBusPropertiesTest`) | 8 encoding, type-filter and streaming-type tests (external backing, phase 6) |
| `typed_router.rs` | 19 | all 19 (`RouterTest`) | |
| `typed_handler.rs` | 10 | `from_fn`, custom ID, equality, hash, debug (`HandlerTest`) | generated IDs (none in Java), the 4 `Rc` delegation tests |
| `typed_endpoints.rs` | 12 | all 12 (`EndpointMapTest`); the owned-message tests read as plain sends, and the missing-endpoint log test checks only that the send is dropped (logging is step 6) | |
| `api.rs` | 64 | typed quote, trade and bar publish and subscribe; nested publish past 64 handlers; unsubscribe, wildcard, priority and isolation; re-entrant order event and trading command sends (each from the other's handler, since step 7a) and the nested chain; the request count; the three response tests; `has_quote_endpoint`; the tap tests for publish, send, response, clear, no tap and re-entrant tap changes (`MessageBusTest`) | external egress and republish (26, phase 6); `try_publish_any` without a bus or with a borrowed bus (thread-local and `RefCell`); option chain owner (phase 7); book deltas (phase 4); the re-entrancy tests for data commands, data responses, account state and execution reports, which wait for those types (phase 3) |
| `switchboard.rs` | 30 | the system topics, engine endpoints, quote, trade, bar and instrument topics, order event topics and their non-match with `events.order.*`, snapshots, and the instruments pattern (`SwitchboardTest`) | book, pipeline, custom, queue and socket state, and reconciliation names, with their phases |
| `timer.rs` | 1 | `time_event_handler_run_dispatches_tap_before_callback`, against `dispatchTimeEvent` (`MessageBusTest`) | |
| `message.rs`, `backing.rs`, `config.rs` | 18 | | external backing (phase 6) |

## Properties (jqwik)

- `isMatching` agrees with the equivalent `java.util.regex` pattern for random topics and patterns.
- Upstream's subscription model fuzz test: any sequence of subscribes, unsubscribes and publishes delivers exactly what a simple model computes (all matching subscriptions, in delivery order), whatever the cache holds.
- Delivery order does not depend on the order of subscription.

## Benchmark (JMH)

`MessageBusBenchmark` in `puma-common/src/jmh`, run with the `gc` profiler (`./gradlew :puma-common:jmh`). Baseline on the development machine (Apple silicon, Java 25, 3 iterations), in ns per operation:

| Benchmark | 1 subscriber | 10 | 50 |
| --- | --- | --- | --- |
| `publishQuote` (exact or wildcard pattern) | 4.5 | 16.4 | 52.6 |
| `publishQuoteViaSwitchboard` (topic lookup, then publish) | 9.4 | 19.6 | 56.7 |
| `publishUntyped` | 4.4 | 16.5 | 52.5 |
| `sendQuote` (one endpoint) | 3.1 | | |

Every case allocates 0 B/op (`gc.alloc.rate.norm` at most 0.0004, the profiler's noise), so the typed publish needs no separate router. Exact and wildcard patterns cost the same once the topic is cached.

## Oracle

The NautilusTrader 2.0.0rc11 wheel exposes the Rust bus through Python (`nautilus_trader.common.MessageBus`): `subscribe(topic, handler, priority)`, `publish`, `has_subscribers`, the counters. `oracle/msgbus_cases.py` drives it and writes `puma-common/src/test/resources/oracle/msgbus-cases.tsv`, which a Java test replays through `MessageBus`:

- **Matching:** 1,485 seeded random topics and patterns (with `*`, `?`, repeated stars and the two-byte `é`), half of the patterns drawn from their topic: whether a subscriber on the pattern receives a publish on the topic.
- **Delivery order:** 300 seeded scripts of subscribes (random priorities), unsubscribes and publishes, including late exact and wildcard subscriptions after a topic is cached: the sequence of handlers each publish reaches.

All 1,785 cases match. The wheel's buses share one thread-local bus, so the script disposes it between cases.

Python handlers get an ID derived from the function's address, so the oracle cannot pin the order between two subscriptions with the same priority and pattern. The scripts give every subscription its own pattern, and the ported upstream tests pin the handler-ID tie-break. The rc11 wheel predates the pinned commit; a row that differs is investigated against the pinned source before either side changes (CLAUDE.md), and pinned if the pinned source agrees with Java, as step 2 did.
