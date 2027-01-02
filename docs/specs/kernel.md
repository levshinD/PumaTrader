# Spec: kernel (clock, message bus, cache, components, actors)

Phase 2. Modules: `puma-core` (clock and timers), `puma-common` (message bus, cache, component lifecycle, actor, logging), `puma-trading` (`Strategy`).
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`. The checkout is sparse (`core`, `model`, `common`, `execution`); step 7 adds `crates/trading` at the same commit.

The Python strategy host has its own spec, [`python-host.md`](python-host.md).

## Phase 2 checks (from the plan)

- Replay: the same input gives a byte-identical event log across 100 runs (step 9).
- JMH baseline for publish-to-handler latency on the bus (step 4).
- A Python strategy receives a quote and submits an order end to end, with the Java-to-Python callback latency measured (step 8).

## Steps

One PR each. Each step lists its exact upstream tests before code starts, as step 9 of phase 1 did, using the classification below.

| Step | Module | Content |
| --- | --- | --- |
| 1 | docs | This spec |
| 2 | `puma-model` | Market data types, with their own spec `data.md` (prerequisite: the bus, cache and actor carry them) |
| 3 | `puma-core` | `Clock`, `TestClock`, `LiveClock`, timers, alerts, `TimeEvent` |
| 4 | `puma-common` | Message bus, with the JMH baseline |
| 5a | `puma-common` | Cache: instruments, market data, general key-value |
| 5b | `puma-common` | Cache: orders and positions, with their indexes |
| 6a | `puma-common` | Component lifecycle, the component registry, minimal logging |
| 6b | `puma-common` | Data commands and responses (`messages/data`), with `Params` in `puma-core` |
| 6c | `puma-common` | `DataActor`: registration, subscriptions and handlers, time events, release, `ShutdownSystem`; `UuidSource` in `puma-core` |
| 6d | `puma-common` | `DataActor` requests, responses and completion groups (`requests.rs`); typed actor lookup in `ComponentRegistry` (`registry.rs`, `access.rs`) |
| 7 (pre) | `puma-model` | `OrderList` (`orders/list.rs`), which the order commands and the order factory need; specified in `orders.md` |
| 7a | `puma-common` | Order commands (`messages/execution`) and the client order ID and order list ID generators |
| 7b | `puma-common` | `OrderFactory`: market, limit, stop-market and stop-limit orders, order lists and brackets; order lists in the `Cache` |
| 7c | `puma-trading` | `Strategy` core: config and IDs, order commands sent to a recording stub endpoint, pending update and cancel marking, cancel all, close position, queries, event dispatch |
| 7d | `puma-trading` | `Strategy` GTD expiry timers, market exit and managed stop |
| 8a | `puma-python` | Jep host, and a quote in to a market order out ([`python-host.md`](python-host.md)) |
| 8b | `puma-python` | The rest of the `pumatrader` strategy API |
| 9 | `puma-testkit` | Determinism replay test |

## Rust sources

| Java | Rust | Size |
| --- | --- | --- |
| `io.pumatrader.core.time.*` | `crates/common/src/clock/{mod,api,virtual}.rs`, `timer.rs`, `live/clock.rs`, `live/timer.rs` | 7,950 lines; 78 + 18 + 33 tests |
| `io.pumatrader.common.msgbus.*` | `crates/common/src/msgbus/*.rs` | 12,950 lines (plus `external/`); 165 tests |
| `io.pumatrader.common.cache.*` | `crates/common/src/cache/*.rs` | 37,800 lines; 600 tests (507 in `tests.rs`) |
| `io.pumatrader.common.component.*` | `crates/common/src/component.rs` | 1,950 lines; 32 tests |
| `io.pumatrader.common.messages.data.*` | `crates/common/src/messages/data/*.rs` | 7,200 lines; 60 tests (with macro expansions) |
| `io.pumatrader.common.messages.execution.*` | `crates/common/src/messages/execution/{mod,submit,modify,cancel,query}.rs` | 1,400 lines; 9 tests |
| `io.pumatrader.common.generators.*` | `crates/common/src/generators/{client_order_id,order_list_id}.rs` | 720 lines; 19 tests |
| `io.pumatrader.common.factories.*` | `crates/common/src/factories/order.rs` | 3,092 lines; 52 tests |
| `io.pumatrader.core.Params` | `crates/core/src/params.rs` | 590 lines; 6 tests |
| `io.pumatrader.common.actor.*` | `crates/common/src/actor/*.rs` | 28,300 lines; 228 tests (197 in `tests.rs`) |
| `io.pumatrader.common.messages.system.*` | `crates/common/src/messages/system/shutdown.rs` | `ShutdownSystem` only, of 980 lines; 13 tests, none for it |
| `io.pumatrader.common.logging.*` | `crates/common/src/logging/` | 7,800 lines; 143 tests (mostly out of scope) |
| `io.pumatrader.trading.Strategy` | `crates/trading/src/strategy/` | 13,100 lines; 189 tests (140 in `mod.rs`, 27 in `core.rs`, 13 in `config.rs`, 6 in `api.rs`, 3 in `binding.rs`) |

## Clock and timers (step 3)

Behaviour:

- `Clock` gives the current time as `UnixNanos` (`timestampNs`, plus `timestampUs`, `timestampMs`), and schedules named time alerts (one-shot) and timers (repeating every interval from a start time, with an optional stop time and `fireImmediately`).
- `TestClock` is upstream's `VirtualClock`: time moves only through `setTime` and `advanceTime(to)`. `advanceTime` returns the due `TimeEvent`s in ascending order of `tsEvent`, then `name`, `tsInit` and `eventId` (`ScheduledTimeEvent`'s ordering), and never fires the same event twice for repeated advances to the same time.
- `LiveClock` is the only class in the core that reads wall-clock time (CLAUDE.md). Its timers fire from a scheduler thread, but they only publish `TimeEvent`s into the inbound Disruptor; handlers run on the engine thread. The Disruptor wiring itself is phase 5 (`puma-live`); step 3 ports `LiveClock`'s time reads and timer arithmetic, and tests them with an injected time source.
- Validation, as upstream: a positive interval; a non-empty name; a stop time after the start unless `allowPast`; with `allowPast` false, refuse a timer whose next event is in the past. Setting a timer with an existing name replaces it. A refused call leaves the existing timer in place.
- Callbacks: a default handler plus named callbacks per timer, as upstream's callback registry. Cancelling a timer during callback execution, cancelling all timers, and `reset` behave as the upstream tests pin.
- `TimeEvent` carries `name`, `eventId`, `tsEvent`, `tsInit`. Event IDs come from the clock's seeded UUID source, never from a random generator without a seed.

Out of scope: `set_timer_zoned` and `TimerSchedule` (irregular and time-zone schedules; they join with time-bar aggregation in phase 8), and Python callback wrappers (step 8 decides how Python callbacks reach the clock).

Tests: port `clock/tests.rs` (78) and `timer.rs` (18), skipping the zoned, schedule and Python-callback tests (16), and the three `ClockApi` borrow-conflict tests (Rust `RefCell` borrowing has no Java equivalent). From `live/clock.rs` and `live/timer.rs`, port the tests of time reads and timer arithmetic; skip the tokio runtime tests.

## Message bus (step 4)

Behaviour (`msgbus/core.rs`, `api.rs`, `matching.rs`, `mstr.rs`, `switchboard.rs`):

- Three patterns: point-to-point (`registerEndpoint`, `deregisterEndpoint`, `send`), publish and subscribe (`subscribe(pattern, handler, priority)`, `unsubscribe`, `publish(topic, message)`), and request and response (a response handler registered per correlation ID, taken once).
- Topics are strings; patterns may use `*` (any run of characters, including none) and `?` (one character). Matching is upstream's greedy backtracking algorithm (`is_matching`). Topics may not contain wildcards; endpoints and topics are validated as `mstr.rs` does.
- Delivery order: higher priority first, then pattern, then handler ID (`Subscription::delivery_order`). Handler IDs are strings, so the order is a pure function of the subscriptions, never of hash codes or registration time.
- Subscribing the same pattern and handler ID twice is a no-op. A late subscription, wildcard or exact, receives the next publish on any topic it matches (upstream's matching cache must never hide it). Unsubscribing one pattern leaves the handler's other patterns in place.
- Counters: messages sent, published, requests and responses, as upstream, and reset on `dispose`.
- Topic and endpoint names from `switchboard.rs` for the types in scope: data topics (quotes, trades, bars, mark, index and funding prices per instrument), order and position event topics per strategy, and the data, risk and execution engine endpoints. The engine endpoints are registered by later phases; step 4 ports the names.

### Deviation: one routing structure, a channel per type

Upstream has two routing paths: typed routers for built-in types (`publish_quote`, `subscribe_quotes`) and an `Any`-based path for everything else, kept apart, so a message published on one path never reaches the other's subscribers. The Java bus has one routing structure keyed by channel, the message class: a publish reaches only the subscriptions of its own channel, the untyped `subscribe` and `publish` are the `Object` channel (upstream's `Any` path), and the typed methods (`subscribeQuotes`, `publishQuote`) are one-line wrappers that fix the channel. This keeps upstream's isolation and delivery order with one implementation. A single untyped structure, as first planned here, would hand a `Bar` to a `Handler<QuoteTick>` on `data.*` (decided 2026-12-27; details in [`msgbus.md`](msgbus.md)). The step 4 JMH baseline confirms the typed publish allocates nothing, so no separate market data router is needed.

The bus is owned by the kernel and passed to components, not held in a thread-local as upstream does. There is one engine thread, so the bus needs no locks; a debug assertion checks the calling thread.

Out of scope: `external/` (Redis and other backings, and their codecs) and `backing.rs`; these join with the event journal in phase 6. Python handler wrappers are step 8.

Tests: port `matching.rs` (4, including the seeded random comparison against a regex), `core.rs` (28), `typed_router.rs` (19) as tests of the single routing structure, `typed_handler.rs` and `typed_endpoints.rs` (22) where they pin behaviour rather than Rust types, `mstr.rs` (18), `message.rs` (4), and `api.rs` (25). `switchboard.rs` (35): port the tests of the topic and endpoint names in scope. Skip `backing.rs` (6) and `config.rs` (4) with the external backing.

## Cache (steps 5a and 5b)

Behaviour (`cache/mod.rs`, `index.rs`, `quote.rs`, `bounded.rs`, `fifo.rs`, `refs.rs`):

- Step 5a: instruments and currencies; quotes, trades and bars per instrument or bar type, newest first, with a capacity per key (`bounded.rs`, `fifo.rs`); mark, index and funding prices; the general key-value store (`add`, `get`); price queries (`price(instrumentId, priceType)`).
- Step 5b: orders and positions, and the indexes that answer the engine's queries: by venue, instrument, strategy, account, side and status (open, closed, emulated, in flight); client to venue order ID; order to position; position to strategy. Index iteration is in a fixed order (insertion or sorted), never a `HashMap`'s (CLAUDE.md).
- The cache is owned by the engine thread. Other components read it through a read-only view (`view.rs`).
- Validation and in-memory errors propagate, as upstream; there is no persistence yet.

Out of scope: the database backing (`database.rs`), persistence, snapshots and restore (phase 6, with the event journal); purge (`purge.rs`, 5, and the purge tests in `tests.rs`, about 60; joins with the live node's memory management in phase 5 or 6); accounts and balances (phase 3); order books and own order books (phase 4); synthetic instruments, greeks, exchange rates (`xrate`), custom data and DeFi (phase 7 or 8); emulated orders and exec algorithms beyond the index fields orders already carry.

Tests: `tests.rs` has 507. By subject: orders about 150, positions about 110, instruments about 50, market data (quotes, trades, bars, mark, index, funding) about 80, and the out-of-scope groups above (purge, snapshot, database and restore, accounts, books, synthetic, greeks, xrate, custom), about 250. The subjects overlap, so step 5a and step 5b each list their exact tests before code starts. Step 5a's exact lists are in [`cache.md`](cache.md): it ports `bounded.rs`, `fifo.rs` and `quote.rs` whole and `config.rs`'s capacity tests. `refs.rs` (18) has no Java counterpart: its `Ref` and `RefMut` wrappers exist for Rust's borrow checks. List queries return sorted results, not upstream's hash-map order (decided 2026-12-27).

## Component lifecycle and actor (step 6)

Component lifecycle (`component.rs`):

- States: PreInitialized, Ready, Starting, Running, Stopping, Stopped, Resuming, Resetting, Disposing, Disposed, Degrading, Degraded, Faulting, Faulted. Triggers: Initialize, Start, StartCompleted, Stop, StopCompleted, Resume, ResumeCompleted, Reset, ResetCompleted, Dispose, DisposeCompleted, Degrade, DegradeCompleted, Fault, FaultCompleted.
- The transition table (29 rules, `ComponentState::transition`) is ported as data, like the order state machine: a two-level `EnumMap`, and any pair not in the table throws.
- Lifecycle methods (`start`, `stop`, `resume`, `reset`, `dispose`, `degrade`, `fault`) run the transition, call the component's hook (`onStart` and so on), then complete the transition. A hook that throws leaves the component in the in-between state, as upstream.

Actor (`actor/`):

- An `Actor` is a component with an ID, a clock, the bus and the cache. It subscribes to data and events (quotes, trades, bars, mark, index and funding prices, instruments, order and position events, time events) and receives them through handlers (`onQuote`, `onTrade`, `onBar`, `onOrderEvent`, `onPositionEvent`, `onTimeEvent`, and so on). Subscribing sends a subscribe command to the data engine endpoint and subscribes the actor's handler to the topic.
- Handlers run only while the actor is running, as upstream; data arriving in other states is dropped.
- `registry.rs` (the actor registry and access by ID) and `access.rs`: port the behaviour, with the registry owned by the kernel. Step 6d serves it from the 6a `ComponentRegistry` (below).
- Requests for historical data (`requests.rs`) are recorded and routed to the data engine endpoint; the data engine is not ported in phase 2, so the tests use a stub endpoint.

Out of scope: indicators and warm-up (`indicators.rs`, `warmup_buffer.rs`; phase 8), order book subscriptions (phase 4), DeFi, signals and custom data beyond the general `Data` path, and Python bindings (step 8).

Tests: `actor/tests.rs` (197) and `registry.rs` (14), `access.rs` (11): port the lifecycle, subscription, handler and timer tests; skip the indicator, warm-up, book, DeFi and Python tests, listed in step 6. `component.rs` (32): port all.

### Step 6a: component lifecycle, registry and logging

Upstream's step 6 is about three times what this spec first assumed: `component.rs` (32 tests), `actor/tests.rs` (196), `registry.rs` (31) and `dispatch.rs` (92). It is split like step 5 (decided 2026-12-27): 6a is the lifecycle, the component registry and logging; the actor follows in three steps, 6b to 6d (below).

Not ported in step 6: `dispatch.rs` and the queued-delivery half of `component.rs` and `registry.rs`. Handlers were called directly until the callback queue was built. Upstream's backtest and live runtimes queue the callbacks of every actor and strategy, Rust and Python alike, so the queue is ported in its own step before 7c ([below](#settled-before-step-7c)). `Component::detach` and `retire_subscriptions`, which let a Python hook run with no Rust borrow held, wait for step 8.

Behaviour (`component.rs`, `enums.rs`):

- `ComponentState` (14 states) and `ComponentTrigger` (15 triggers), named as upstream displays them (`PRE_INITIALIZED`, `START_COMPLETED`). The 29-rule table is data; any other pair throws `IllegalStateException("Invalid state trigger READY -> STOP")`.
- `initialize` applies `Initialize`. `start`, `stop`, `resume` and `degrade` apply the trigger, run the hook (`onStart` and so on), then apply the completing trigger. A hook that throws leaves the component in the in-between state (`Starting`) and the exception propagates.
- `fault`: `Fault`, `onFault`, then subscriptions are released whether or not `onFault` threw, then `FaultCompleted` only if it did not.
- `reset`: `Reset`, `onReset`; if it threw, the component stays `Resetting` and keeps its subscriptions; otherwise subscriptions are released, then `ResetCompleted`.
- `dispose`: `Dispose`, `onDispose`; if it threw, `Fault` and `FaultCompleted` (to `Faulted`, without calling `onFault`) and the exception propagates, keeping subscriptions; otherwise subscriptions are released, then `DisposeCompleted`.
- `releaseSubscriptions()` is a hook with an empty default that must be idempotent. The actor overrides it in 6b.
- Default hooks: `onStart`, `onStop`, `onResume` and `onReset` log upstream's warning that the handler was not overridden; `onDispose`, `onDegrade` and `onFault` do nothing.
- State predicates: `isReady`, `notRunning`, `isRunning`, `isStopped`, `isDegraded`, `isFaulted`, `isDisposed`.

Component registry. Upstream keeps a thread-local registry; the Java registry is an instance the kernel owns (`ComponentRegistry`, insertion-ordered). By ID: `start`, `stop`, `reset`, `dispose`, `releaseSubscriptions` and `state`; `register`, `get`, `remove` (returns the removed component) and `deregister`. An unknown ID throws `IllegalStateException("Component 'X' not found in registry")` (upstream says "global registry"). Upstream refuses a call on a component that is already borrowed, which happens when a hook calls back into the registry for its own component. The Java registry marks a component busy for the length of a call, refuses a reentrant one with `IllegalStateException("Component 'X' is busy: a lifecycle call on it is already running")`, and clears the mark when the call ends, also when its hook throws.

Java shape:

- `io.pumatrader.common.component`: `ComponentState`, `ComponentTrigger`, `Component` (the interface: ID, state, lifecycle and predicates), `ComponentBase` (an abstract class that holds the state, implements the lifecycle as final methods and has protected hooks), `ComponentRegistry`.
- `register(TraderId, Clock, Cache, MessageBus, LogSink)`, and an overload without the sink that logs through SLF4J. Upstream's `register` has no bus, because its bus is thread-local; the Java bus is an object, so it is passed in. `ComponentBase.register` stores them and creates the component's logger, and refuses a second registration (`Component X already registered with trader T`, after upstream's `DataActorCore::register`). Using them before registering throws. A default hook's warning needs the logger, so an unregistered component logs nothing (upstream logs through its global logger).
- An `Error` thrown by a hook (a Rust panic) is not caught: the component stays in the in-between state, and `dispose` does not fault.
- Hooks throw unchecked exceptions where upstream returns `anyhow::Result`.

Tests from `component.rs` (26 of 32), with the Java registry and a test component like upstream's (hooks that fail on demand, a release counter):

- Transition table: `transition_rejects_invalid_trigger` (every pair not in the table, not only upstream's cases), `transition_accepts_valid_trigger` (all 29), `state_predicates_match_the_current_state`, `is_disposed_only_after_disposal`, `initialize_advances_from_pre_initialized`.
- Hooks: `start_halts_transition_when_on_start_fails`, `stop_halts_transition_when_on_stop_fails`, `resume_halts_transition_when_on_resume_fails`, `degrade_halts_transition_when_on_degrade_fails`, `reset_retains_subscriptions_when_on_reset_fails`, `reset_releases_subscriptions_on_success`, `dispose_faults_and_retains_subscriptions_when_on_dispose_fails`, `dispose_releases_subscriptions_on_success`, `fault_releases_subscriptions_even_when_on_fault_fails`, `fault_releases_subscriptions_on_success`, `lifecycle_error_returns_without_logging` (each failing hook: the state, the release count, and nothing logged at error level; upstream's shutdown-on-error trigger has no Java counterpart yet).
- Registry: `component_borrow_tracking_prevents_double_borrow`, `component_borrow_released_after_lifecycle_call`, `component_borrow_released_on_panic` (as the busy mark: cleared after a call, and after a hook throws), `registry_entry_points_reject_unknown_component`, `registry_entry_points_reject_borrowed_component` (a hook calling its own component's entry points through the registry), `registry_entry_points_drive_the_full_lifecycle`, `release_component_subscriptions_invokes_the_component_hook`, `deregister_component_removes_only_the_named_component`, `component_registry_debug_reports_components_and_borrows` (as `toString`), `registry_remove_returns_the_registered_component`.
- Skipped (6), with `detach` and queued delivery to step 8: `registry_entry_points_reject_a_held_allocation_under_queued_delivery`, `lifecycle_runs_a_detached_hook_between_its_transitions`, `lifecycle_completes_a_failed_detached_hook`, `lifecycle_prepares_no_detached_hook_for_an_invalid_transition`, `lifecycle_steps_hold_the_allocation_under_queued_delivery`, `fault_drops_its_retired_values_after_the_last_step`.

Property (jqwik, `ComponentLifecyclePropertiesTest`): random lifecycle calls, with hooks that fail one time in five, match a model of the rules above call by call: the state, whether the call throws, and the release count. A component that reaches `DISPOSED` or `FAULTED`, which no rule leaves, is replaced by a fresh one. Of about 6,800 calls over 500 runs, 23% complete, 7% fail in a hook and 70% are refused by the table.

### Logging

Upstream's `logging/` (7,800 lines, 143 tests) is a full logging system: a writer thread, file rotation, colour, filtering per component. Phase 2 ports only what components need: a logger per component name, levels, and a timestamp taken from the component's `Clock`, so backtest logs carry simulated time and are reproducible. It writes through the SLF4J API, with no binding in the core modules; `puma-boot` and the tests choose the binding. File rotation, colour and the writer thread are left to the SLF4J binding. Port no logging tests except those that pin the line format, if the determinism test (step 9) compares logs.

Step 6a's shape (`io.pumatrader.common.logging`): a `ComponentLogger` per component, with `debug`, `info`, `warn` and `error`, which builds a `LogLine` (the clock's time, level, trader ID, component ID, message) and hands it to a `LogSink`. The default sink writes through SLF4J (logger name `{traderId}.{componentId}`), so the core modules take only `slf4j-api`. A line's text is upstream's plain format, `{ISO 8601 time} [{LEVEL}] {traderId}.{componentId}: {message}`. Tests use a recording sink instead of an SLF4J binding. Of `logger.rs`'s tests, two pin the line format and are ported: `test_log_line_display` and `test_log_line_wrapper_plain_string` (checked here against the whole line). The time is upstream's `unix_nanos_to_iso8601` (`core/src/datetime.rs`), nine fractional digits and a `Z`, added to `puma-core` as `UnixNanos.toIso8601` with its tests (`test_unix_nanos_to_iso8601`, the Jiff-oracle cases with `java.time` as the oracle, the proptest, and `test_iso8601_roundtrip`; the cases above `i64::MAX` do not apply to a Java `long`). The library is `slf4j-api` 2.0.20.

### Steps 6b to 6d: the actor

The actor is too large for one step. `data_actor.rs` (7,300 lines) and `actor/tests.rs` (196 tests) rest on the data command messages (`messages/data/`, 7,200 lines), which no earlier step ported. It is split in three (decided 2026-12-27):

- 6b: the data commands and responses the actor sends and receives, and `Params`.
- 6c: `DataActor`: registration, subscribe and unsubscribe, handlers gated on `Running`, publishing, timers, cache and clock access, and releasing subscriptions. The routing checks that read the cache (`quote_routing`, `ensure_subscription_routes`, `SubscribeCommand::validate_routing`) come with it.
- 6d: historical requests and their responses (`requests.rs`, `request_*`, `on_historical_*`), and the actor registry (`registry.rs`, `access.rs`).

Step 6d's tests are listed in its section below.

### Step 6b: data commands and responses

Behaviour (`messages/data/{mod,subscribe,unsubscribe,request,response,identifiers}.rs`, `core/src/params.rs`):

- Commands are immutable values sent to the data engine endpoint. `DataCommand` is a subscribe, an unsubscribe or a request. Each subscribe and unsubscribe command carries the command ID, an optional client ID and venue, `tsInit`, an optional correlation ID and optional `Params`. A subscribe or unsubscribe command with neither a client ID nor a venue is refused (``Both `client_id` and `venue` were None``). `SubscribeInstruments` and `UnsubscribeInstruments` always carry a venue.
- Identifier lists: quote, trade, instrument, mark price, index price and funding rate commands carry a list of instrument IDs, and bar commands a list of bar types, as upstream's v2 lists do. A list is normalized when built: duplicates are removed in first-occurrence order, and an empty list is refused (`instrument IDs cannot be empty`, `bar types cannot be empty`). `withInstrumentIds(...)` and `withBarTypes(...)` project a command onto other members, keeping every other field. `singleInstrumentId()` and `singleBarType()` give the one member, or throw `subscription requires one instrument ID on this adapter path, received 2` (`request` for requests). `ensureRoutableInstrumentIds` and `ensureRoutableBarTypes` check that a list is non-empty and unique, and that it spans one venue unless a client ID is given (`multiple instrument venues require an explicit client ID`).
- `SubscribeCommand.toUnsubscribe(commandId, tsInit, correlationId)` builds the matching unsubscribe command with the same members, client, venue and params.
- `UnsubscribeCommand.group(commands)` merges releases that share a family, command ID, `tsInit`, correlation ID, client, venue and params into one command, keeping the first command's position and the members' order. Releases that differ in any of these stay apart. This is how the actor's release sends one command per original subscription (6c).
- Requests (`RequestInstrument`, `RequestInstruments`, `RequestQuotes`, `RequestTrades`, `RequestFundingRates`, `RequestBars`, `RequestJoin`) carry a request ID, an optional client ID, `tsInit`, optional params, and, by type, a time window (`start`, `end`), a positive `limit` and the identifier list. `RequestCommand.venue()` is the venue of the first member (the first bar type's instrument, for bars), and none for an empty list. `RequestJoin` refuses an empty list of request IDs (`request_ids must not be empty`), and `withDates(start, end, tsInit, requestId)` gives the bootstrap leg: the same request IDs and params, the new window, a new request ID, and the parent's request ID as its correlation ID.
- Responses (`InstrumentResponse`, `InstrumentsResponse`, `QuotesResponse`, `TradesResponse`, `FundingRatesResponse`, `BarsResponse`) carry the correlation ID (the request's ID), the client ID, the members, the data, the window, `tsInit` and params. `DataResponse` gives `kind()` (`Quotes`, `Bars` and so on) and `recordCount()` (none for a single instrument). `trimToBounds()` keeps the rows from the first with `tsInit >= start` to the last with `tsInit <= end`, without sorting, as upstream (`range_for_bounds`); an unbounded side keeps everything on that side.
- `DataResponseEnvelope` wraps a response for delivery: `completed`, an optional sub-correlation ID and an optional failure reason. `terminal(correlationId, reason)` completes a request with no payload; `withFailure(reason)` completes it, keeping the payload. An envelope with no payload must be complete, and one with a failure reason always is. `DataRequestFailed` is a request ID, a reason and optionally the data returned before the failure.
- `Params` (`core/src/params.rs`) is an immutable map from names to JSON-like values, iterated in insertion order and compared without regard to order. It has typed getters that return nothing for a missing key or a value of another type. `isParentSubscription(params)` reads the `is_parent` flag.

Java shape:

- `io.pumatrader.common.messages.data`: sealed interfaces `DataCommand`, `SubscribeCommand`, `UnsubscribeCommand`, `RequestCommand` and `DataResponse`, with one record per command and response type. Shared accessors (`commandId`, `clientId`, `venue`, `tsInit`, `correlationId`, `params`) are on the sealed interfaces; the list commands also implement `InstrumentListCommand` or `BarTypeListCommand` (`instrumentIds`, `withInstrumentIds`, `singleInstrumentId`, and the bar type equivalents). Upstream's `DataResponse::client_id` and the like are `match` arms over every variant; in Java they are record components that each permitted record declares. `IdentifierLists` holds the normalizing and routing checks. A wrong count throws `IdentifierCountException`, an `IllegalArgumentException`.
- Records compare every field. Upstream compares the `SubscribeCommand` and `UnsubscribeCommand` enums by command ID alone. Its tests compare the JSON of the commands instead, which is what record equality does. 6c revisits this if the actor needs equality by ID.
- Optional values are `@Nullable` record components, as elsewhere in the core: client ID, venue, correlation ID, params, and the time window as nanoseconds (`@Nullable Long`). Upstream's requests carry their window as `jiff::Timestamp` and its responses carry `UnixNanos`; Java uses nanoseconds for both. The limit is a `@Nullable Integer` that must be positive (`NonZeroUsize`).
- Data lists are immutable copies (`List.copyOf`), so a trimmed response never changes the list it came from. Upstream shares the rows (`Arc`) and narrows a view of them; that is an allocation detail, and its pointer tests are skipped.
- `RequestJoin.withDates` takes the new request ID as an argument. Upstream calls `UUID4::new()`, a random source without a seed (CLAUDE.md). The caller passes an ID from its seeded source.
- `io.pumatrader.core.Params`, with values as a sealed `ParamValue`: `Null`, `Bool`, `Int` (`long`), `Real` (`double`), `Text`, `Array` and `Obj` (nested `Params`). These are the JSON kinds of upstream's `serde_json::Value`. The getters are `getLong`, `getUnsignedLong` (a non-negative `Int`), `getBoolean`, `getString` and `getDouble`. A `double` here is an edge value from configuration or the Python boundary, never used in engine arithmetic. `Params` goes in `puma-core` because upstream keeps it in `nautilus_core` and the model will need it for `DataType` metadata.
- No serialization. Upstream's tests compare JSON from `serde`; the Java tests compare records. Wire formats come with the event journal (phase 6).

Out of scope:

- Custom data: `SubscribeCustomData`, `UnsubscribeCustomData`, `RequestCustomData` and `CustomDataResponse` need `DataType` and `CustomData` in `puma-model` (`model/src/data/{data_type,custom}.rs`, 2,200 lines, 48 tests). They join with signals, which are custom data too, in the step that first needs them.
- Order books: the book commands, requests and responses (phase 4).
- Instrument status and close: the model types are not ported. They join with the live Deribit adapter (phase 5).
- Option greeks, option chains and `RequestOptionChainReferencePrice` (phase 7, with options analytics).
- DeFi (`messages/defi`), system and execution messages (`messages/mod.rs`; execution commands are step 7 and phase 3), and Python.

Tests (46 ported, 22 skipped):

- `identifiers.rs` (5 of 5): `converts_single_inputs`, `converts_collection_inputs_in_first_occurrence_order`, `rejects_empty_collection_inputs`, `normalizes_full_bar_types_in_first_occurrence_order`, `rejects_empty_bar_type_inputs`. Upstream's seven input forms (an ID, arrays, slices, vectors) are one `List` factory and a single-member overload in Java.
- `mod.rs` (23 of 33):
  - `test_bar_request_uses_first_venue`, with both cases (standard and composite).
  - `failure_envelopes_complete_the_request` and `deserialized_failure_envelopes_complete_the_request`, as the envelope's construction rule.
  - The `identifier_message_tests!` triple (dispatch projection, release grouping, list normalization) for six families: quotes, trades, instrument, mark prices, index prices and funding rates (18 tests). The normalization test builds the command with a repeated and an empty list, instead of deserializing one.
  - `bar_lists_serialize_normalize_and_project_metadata` and `bar_release_grouping_preserves_metadata_boundaries`.
  - Skipped (10): the triple for instrument status, instrument close and option greeks (9), and `test_book_identifier_lists_preserve_settings` (books).
- `request.rs` (10 of 13):
  - `instrument_request_tests!` for instrument, quotes, trades and funding rates (4).
  - `test_bars_request_identifier_lists`.
  - The `RequestJoin` tests: `test_new_assigns_every_field`, `test_new_rejects_empty_request_ids`, `test_with_dates_correlates_the_leg_back_to_the_parent`, `test_with_dates_replaces_rather_than_merges_the_parent_window` and `test_with_dates_always_mints_a_fresh_request_id`. The last one, as two calls with two IDs from a seeded source.
  - Skipped (3): the book snapshot, book depth and book deltas requests.
- `response.rs` (4 of 5):
  - `test_quote_response_shares_supplied_buffer`, as the fields a response keeps.
  - `test_shared_response_trim_keeps_existing_allocation` (the three cases, as the rows kept).
  - `test_shared_response_trim_preserves_other_consumers`.
  - `test_response_trim_preserves_narrowed_backing` (all nine cases).
  - Skipped (1): `test_quote_response_vector_constructor_keeps_row_allocation` (a Rust allocation check).
- `subscribe.rs` (0 of 4): the four option chain tests (phase 7).
- `messages/mod.rs` (0 of 2): system and execution message display.
- `params.rs` (4 of 6):
  - `test_params_getters`.
  - `test_params_shared_reads_and_serialization`, reads and equality only.
  - `test_params_derivation_preserves_original_and_shared_values`.
  - `test_params_empty_and_order_independent_equality`.
  - Skipped (2): `test_params_shared_storage_accounts_for_materialization` (heap accounting) and `test_params_ref_get_usize_respects_target_width` (Java has no `usize`).
- Added: every subscribe and unsubscribe record with an optional venue refuses a missing client and venue, and so does `RequestInstruments`. `toUnsubscribe` maps each of the eight families. `group` passes venue-wide releases through unmerged. `ensureRoutableInstrumentIds` and `ensureRoutableBarTypes` are tested for each refusal. Every response family reports its kind and record count and trims by `tsInit`. A positive limit and the `is_parent` flag are tested too.
- Property (jqwik, `UnsubscribeGroupPropertiesTest`): over 1,000 runs of up to 20 random releases drawn from one to four routes, `UnsubscribeCommand.group` gives one command per route in order of first appearance, keeps each member once and in input order, never merges two commands whose metadata differs, passes venue-wide releases through, and is idempotent. In about 54% of runs at least two releases merge.

### Step 6c: `DataActor` subscriptions and handlers

Behaviour (`actor/data_actor.rs`, `DataActor` and `DataActorCore`):

- **Identity and registration.** An actor's ID comes from its config and defaults to `DataActor`. `register` stores the trader ID, clock, cache, bus and logger, as `ComponentBase` does (step 6a). It also registers the actor as its clock's default time-event handler, then initializes the actor (`READY`). A second `register` is refused (`DataActor X already registered with trader T`) and keeps the first dependencies.
- **Handlers.** Each subscribed type arrives through a final `handle*` method that calls the matching hook: `onQuote`, `onTrade`, `onBar`, `onMarkPrice`, `onIndexPrice`, `onFundingRate`, `onInstrument` and `onTimeEvent`. Data that arrives while the actor is not `RUNNING` is dropped. A hook that throws a `RuntimeException` is logged at `ERROR` and does not stop delivery; an `Error` propagates. Every hook has an empty default.
- **Subscribing.** `subscribeQuotes`, `subscribeTrades`, `subscribeMarkPrices`, `subscribeIndexPrices`, `subscribeFundingRates` and `subscribeInstrument` take a list of instrument IDs (or one ID); `subscribeBars` takes bar types; `subscribeInstruments` takes a venue. Each takes an optional client ID and params. Each call:
  1. Normalizes and validates the list before any effect, as `IdentifierLists` (step 6b) and the routing rules below. An invalid list throws `IllegalArgumentException("invalid quote subscription identifier list: ...")` and changes nothing.
  2. Builds one command: the list, the client, the venue when every member is on one venue (otherwise none), a new command ID, the clock's time, and the params.
  3. For each member whose topic the actor is not yet subscribed to, subscribes the handler on the bus and retains that member's projection of the command as the subscription's identity.
  4. Sends one command for the newly acquired members, if any, to `DataEngine.queue_execute`.
  A member already subscribed keeps its first identity (client, params, command ID); the duplicate is logged at `WARN` and sends nothing.
- **Routing.**
  - Quotes: a list must be all synthetic or all client-routed, unless the client is an external data client in the cache (`quote identifier lists cannot mix client, synthetic, and spread routes`).
  - Trades: a list is split into one command for its client-routed members and one per synthetic venue.
  - Instrument (by ID): with more than one member, a synthetic member needs an external data client (`Cannot subscribe synthetic instruments for this data type`).
  - Bars subscribe on the topic of the bar type's standard form, so a composite bar type and its standard form share one subscription.
  - Upstream's third quote route, aggregated spreads, needs spread instruments; it joins with combos (phase 7).
- **Unsubscribing.** `unsubscribe*` validates the list the same way, removes the members the actor holds, and releases their retained identities. Members it does not hold are ignored, so a repeated unsubscribe sends nothing. The client and params given to `unsubscribe*` are not used. Releasing groups the retained identities by the command that acquired them, merges each group with `UnsubscribeCommand.group`, and sends one unsubscribe per merged group. Each unsubscribe gets a new command ID and the clock's time, and keeps the acquisition's members, client, venue and params. `unsubscribeInstruments` releases the venue-wide subscription the same way.
- **Releasing everything.** `releaseSubscriptions` (the 6a hook, run by `reset`, `dispose` and `fault`) unsubscribes every handler family. It goes family by family, in upstream's order (instruments, quotes, trades, bars, mark prices, index prices, funding rates), and in topic order within a family. It then sends the releases as above: the list subscriptions first, merged by acquisition, then the venue-wide instrument subscriptions, each with a new command ID, as upstream's `unsubscribe_all`. It is idempotent, and does nothing before registration. So the lifecycle rules of 6a decide when subscriptions are released: a failed `reset` or `dispose` keeps them, and `fault` releases them even when `onFault` throws.
- **Other calls.**
  - `shutdownSystem(reason)` publishes a `ShutdownSystem` command (trader ID, component ID, optional reason, a new command ID, the clock's time) on `commands.system.shutdown`.
  - `onSave()` returns named byte arrays (empty by default) and `onLoad(state)` receives them.
  - `clock()` and `cache()` (step 6a, protected) give the registered clock and cache. `cache()` returns the read-only `CacheView` ([below](#read-only-orders-and-positions)).
  - Handler counts for each of the seven families (`quoteHandlerCount()` and so on) and `hasQuoteHandler`, `hasTradeHandler` and `hasBarHandler` are exposed, as upstream's, for tests.
- Calling a subscribe or unsubscribe method before `register` throws `IllegalStateException`.

Java shape:

- `io.pumatrader.common.actor`:
  - `DataActor`, an abstract class extending `ComponentBase`, with the hooks above as protected methods.
  - `DataActorConfig` (component ID, `logEvents`, `logCommands`).
  - A package-private `ActorSubscriptions`, which holds each family's subscriptions in a `TreeMap` keyed by topic, so iteration is in topic order without sorting (CLAUDE.md: no hash order in output). Upstream keeps a hash map per family and sorts it when releasing.
  - Upstream's split between the `DataActor` trait (facade) and `DataActorCore` (bookkeeping that takes a handler) becomes one class. Its bus handlers are method references to the `handle*` methods, created once per actor when it registers (a constructor may not let `this` escape), with IDs `{actorId}.quotes` and so on.
  - `UnsubscribeCommand` (step 6b) gains `withCommandId`, which gives each merged release its new command ID.
- `io.pumatrader.common.messages.system.ShutdownSystem` (`messages/system`), a record.
- **Seeded IDs** (decided 2026-12-27). Upstream mints command IDs with `UUID4::new()`, a random source without a seed. `Component.register` gains a `UuidSource` (`io.pumatrader.core`, a seeded generator that `EventIds` also implements), so one kernel-owned seed drives every component's IDs. The 6a `register` overloads and tests change to pass it.
- `Cache` gains upstream's external data clients: `addExternalDataClient`, `isExternalDataClient`, `hasExternalDataClients`, and `externalDataClients` (sorted). `reset` keeps them, as upstream.
- **Logging.** Commands sent are logged at `INFO` when `logCommands` is set (`[CMD]--> ...`). Upstream also logs every received message at `DEBUG` and every message dropped while not running at `TRACE`. Those per-message lines are not ported: on the quote path they would build a log line for every tick. They come back if the determinism log (step 9) needs them.

Out of scope, with their tests:

- Requests and responses, and the actor registry: 6d (below).
- Books (phase 4); signals, queue and socket state (phase 5); instrument status and close (phase 5); option greeks and chains (phase 7).
- Custom data, `publishData` and `subscribeData`: with `DataType` and `CustomData` (step 6b, out of scope).
- Synthetic instruments (`addSynthetic`) and spread routes (phase 7), DeFi, bar warm-up and indicators (phase 8).
- `detach` (step 8), and Python.

Tests from `actor/tests.rs` (48 of 196), with a test actor that records what it receives and a recording endpoint on `DataEngine.queue_execute`:

- Identity, registration and the lifecycle (7):
  - `test_data_actor_default_actor_id_is_the_type_name` (the default ID `DataActor`)
  - `test_data_actor_component_id_erases_actor_id`
  - `test_registered_clock_dispatches_time_events_only_while_actor_is_running`
  - `test_data_actor_rejects_second_registration_without_replacing_dependencies`
  - `test_data_actor_clock_api`
  - `test_on_save_and_on_load`
  - `test_shutdown_system_publishes_command` (both cases)
- Commands and routes (17):
  - `test_subscription_facade_sends_exact_command_matrix` (the eight families in scope)
  - `test_trade_lists_preserve_explicit_client_and_synthetic_routes` (both cases)
  - `test_quote_list_release_preserves_acquisition_boundaries`
  - `test_identifier_list_subscriptions_retain_each_instrument_route` (quotes and trades)
  - `test_identifier_list_subscription_delivers_and_releases_each_topic`
  - `test_invalid_identifier_list_has_no_subscription_effects` (all cases)
  - `test_release_subscriptions_emits_retained_unsubscribe_commands` (the families in scope)
  - `test_release_subscriptions_emits_commands_in_topic_order`
  - `test_duplicate_subscription_keeps_first_identity`
  - `test_repeated_unsubscribe_does_not_emit_fallback_command`
  - `test_reset_releases_subscription_before_restart`
  - `test_failed_reset_retains_subscriptions`
  - `test_failed_retirement_subscription_release` (both cases)
  - `test_instrument_lists_acquire_and_release_original_routes`
  - `test_bar_lists_preserve_standard_ownership_and_original_routes`
  - `test_actor_bar_lists_reject_invalid_venues_before_effects`
  - `test_actor_lists_validate_routes_before_retaining_members` (the `Quotes` and `Instrument` cases; the six book, status, close and greeks cases are skipped)
- Receiving and unsubscribing (16): `test_subscribe_and_receive_` and `test_unsubscribe_` for quotes, trades and bars; `test_subscribe_and_receive_` for instruments, instrument, mark prices, index prices and funding rates; `test_unsubscribe_` for instruments, instrument, mark prices, index prices and funding rates.
- Handler tracking (8):
  - `test_data_actor_core_tracks_quote_handlers` and `test_data_actor_core_removes_quote_handler_on_unsubscribe`
  - the same pair for trades and for bars
  - `test_data_actor_core_multiple_subscriptions_tracked`
  - `test_release_subscriptions_removes_every_handler_family_and_is_idempotent` (the families in scope)
- Skipped (148), by subject:
  - requests and responses (34) and the actor registry (4) in 6d
  - bar warm-up (19)
  - books (16)
  - signals, queue and socket state (30)
  - custom data and `publish_data` (8)
  - DeFi (10)
  - options, instrument status and close (10)
  - synthetics and spread routes (5)
  - queued delivery and Rust borrows (7)
  - Rust facades, macros and owned cache reads (5); the cache API tests check that reads return copies, not borrows, which Java's read-only view gives by construction
- Added:
  - a hook that throws is logged and does not stop the next delivery
  - an unregistered actor refuses to subscribe
  - a composite and a standard bar type share one subscription
  - `Cache` external data clients survive `reset` (`CacheTest`; the data-client half of upstream's `test_cache_external_clients_are_independent_and_survive_reset`)
  - data is dropped unless the actor is running, an `Error` from a hook propagates, `register` initializes the actor, and commands are logged only with `logCommands`
  - the actor reads the cache it was registered with
  - a `UuidSource` with the same seed gives the same IDs (`UUID4Test`), and two actors with the same seed send the same commands
- Property (jqwik): random subscribe and unsubscribe calls over a few instruments, clients and params, checked against a model (`DataActorSubscriptionPropertiesTest`, quotes and trades, 500 tries). Subscribes take one or two members and unsubscribes up to four, so that about a third of runs release several acquisitions at once. The model holds the set of held topics and each one's retained identity. The checks: the subscriptions on the bus equal the held topics, every subscribe command holds only newly acquired members, and every unsubscribe sends, per acquisition and in first-seen order, one release with that acquisition's identity and a new command ID. A final `releaseSubscriptions` leaves the bus empty, and releases each held member exactly once.

### Step 6d: requests, responses and the actor registry

Behaviour (`actor/data_actor.rs` `request_*`, `handle_response` and `request_group`; `actor/requests.rs`):

- **Requests.** `requestInstrument`, `requestQuotes`, `requestTrades`, `requestFundingRates` (instrument lists, or one ID), `requestBars` (bar types) and `requestInstruments` (a venue) take an optional window (`start`, `end`, UNIX nanoseconds), a limit where upstream has one, an optional client and params, and return the request ID. Each call:
  1. Checks its input before any effect. Lists are normalized and checked as `IdentifierLists` (step 6b); unlike subscriptions, the error is upstream's message unwrapped (`instrument IDs cannot be empty`). The window is checked against the clock: `start was > now`, `end was > now`, `start was > end`. Quotes and trades accept a limit only for one instrument (`A record limit is unsupported for multi-instrument quotes requests`). Bars must be standard (`Composite bar types are not supported for `request_bars`, was ...`). `requestInstruments` needs a venue or a client (6b).
  2. Takes a new request ID from the seeded `UuidSource` and the clock's time as `tsInit`.
  3. Registers the actor's response handler (`{actorId}.responses`, made at registration) on the bus for the request ID, records the request as pending, and sends it to `DataEngine.queue_execute` through `sendRequest`, so the bus counts it as a request. With `logCommands` it is logged as `[CMD]--> ...`, as upstream.
- **Responses.** `handleResponse` takes a `DataResponseEnvelope`, or a bare `DataResponse` as completing (upstream's `send_response`). It runs in any state: upstream does not gate responses on `RUNNING`. A response for a request that is not pending is dropped. Otherwise the payload goes to its hook (`onInstrument` for one or many instruments, `onHistoricalQuotes`, `onHistoricalTrades`, `onHistoricalBars`, `onHistoricalFundingRates`), then the envelope to `onDataResponse`. A completing envelope completes the request first, with its failure reason; partial envelopes keep it pending. A hook that throws is logged and does not stop the completion.
- **Completion groups** (`request_group`). `requestGroup(ids, requestId)` registers a group of the actor's requests and groups, under `requestId` or a new ID, and returns its ID. When every child is complete, the group sends one payload-free terminal envelope to `onDataResponse`, failed with the first failed child in the order given (`Request {id}: {reason}`); the other children are not cancelled. Groups may hold groups and share children, and completed IDs stay groupable until the requests are cleared. A group notifies only while no response is being delivered: one made ready inside a response hook notifies after the outermost delivery returns, and groups made ready by one completion notify in registration order, breadth first. A group of completed children notifies before `requestGroup` returns. An empty list, a duplicate or unknown ID, or a group ID already in use is refused (`Request group must not be empty`, `Duplicate request ID in group: X`, `Unknown request ID: X`, `Request ID already registered: X`) and registers nothing; a new group ID is drawn only after the children pass.
- **Completions** (added in step 8b, for Python callbacks). `setNextCompletion` gives the next request or group a function that runs with its ID once it has completed, after `onDataResponse` and even if that hook threw. A clear drops it.
- **Cleanup.** `releaseSubscriptions` (run by `reset`, `dispose` and `fault`) first forgets every pending request and group and takes the pending requests' handlers off the bus (`clear_pending_requests`), then releases the subscriptions as in 6c. A handler registered on the bus by someone else, even under a group's ID, is left. Clearing starts a new generation, so a response whose hook reset the actor completes nothing afterwards; upstream compares `Rc` pointers, the Java class a counter. `stop` keeps pending requests, and the 6a rules decide the rest: a failed `reset` or `dispose` keeps them, `fault` clears them even when `onFault` throws.
- `isPendingRequest(id)` and `pendingRequests()` report pending requests and groups. `pendingRequests()` is in registration order, where upstream's is unspecified (hash order).

Java shape:

- `io.pumatrader.common.actor.ActorRequests` (package-private, `requests.rs`): the request states, groups, parent links and the ready queue in insertion-ordered maps, a delivery depth and a generation counter. `begin` opens a `Scope`, `leave` closes it once; upstream closes it when the `ResponseScope` drops.
- `DataActor` gains the request methods, `handleResponse`, the `onHistorical*` and `onDataResponse` hooks, `requestGroup`, `isPendingRequest` and `pendingRequests`.
- **Actor registry** (decided 2026-12-28). Upstream keeps a thread-local actor registry next to the component registry, for typed access by ID. Actors are components here, and response handlers point at the actor directly, so typed lookup is needed only by the trader and the Python host. It goes in the 6a `ComponentRegistry`: `get(id, type)` throws for a missing component (`Component 'X' not found in registry`) or another type (`Component type mismatch for 'X': expected A, found B`), and `find(id, type)` returns an empty `Optional` instead; `contains` and `size` too. One registry means an actor cannot be registered in one and missing from the other. Upstream's checked access (`access.rs`), which refuses a borrowed actor, guards Rust aliasing and is not ported: a lookup returns the reference whether or not a lifecycle call on it is running.
- `MessageBus` gains `responseHandlerCount()`, for tests (upstream's tests read `correlation_index`).

Out of scope, with their tests: custom data, book and option chain requests (as 6c); bar warm-up (`update_subscriptions`, phase 8), which `requestBars` refuses (`Bar warm-up (`update_subscriptions`) is not supported yet`) rather than ignores; queued delivery, detached callbacks and the Python group step (step 8).

Tests (35 ported, 1 skipped from `requests.rs`; the rest of `registry.rs` and `access.rs` skipped):

- `actor/tests.rs`, requests (17 of 25), in `DataActorRequestsTest`:
  - `test_request_instrument`, `test_request_instruments`, `test_request_quotes`, `test_request_trades`, `test_request_funding_rates`, `test_request_bars`
  - `test_request_quotes_accepts_equal_start_and_end`, `test_request_quotes_rejects_invalid_time_range` (3 cases), `test_request_bars_rejects_composite_type_without_registering_or_sending`
  - `test_request_facade_sends_exact_command_matrix` (the families in scope)
  - `test_request_envelopes_preserve_handler_and_allow_completion_chaining`, `test_request_group_preserves_payload_and_terminal_order` (2 cases), `test_request_group_cleanup_preserves_unrelated_bus_handler`, `test_request_group_cleanup_during_delivery` (4 cases)
  - `test_request_group_chains_through_sync_command_queue`: Java has no data command queue yet, so the recording endpoint is the queue, and each drain answers the requests queued before it began
  - `test_request_handler_lifecycle` (4 cases), `test_failed_retirement_request_cleanup` (3 cases, released through the `ComponentRegistry`)
  - Skipped (8): book snapshot, deltas and depth requests (3), `test_request_data` and `test_handle_data_response_preserves_custom_data_payload_shape` (custom data), the two queued-delivery response tests (ported later with the [callback queue](#queued-callbacks)), and `test_response_for_a_missing_actor_logs_its_route` (step 8; Java handlers capture the actor, so there is no route to miss).
- `requests.rs` (4 of 5), in `ActorRequestsTest`: `groups_wait_for_all_children_and_preserve_failure_order`, `completed_children_remain_joinable_and_scopes_defer_notifications`, `invalid_group_has_no_effects` (3 cases), `clear_invalidates_scopes_and_discards_ready_groups`. Skipped: `replacement_lifecycle_rejects_old_response_scope` (Rust's `Clone` of the lifecycle; nothing copies it in Java).
- Registry (14), in `ComponentRegistryLookupTest`:
  - `actor/tests.rs` (4): `test_register_and_get` (2 cases), `test_get_nonexistent`, `test_get_actor_unchecked_panic`, `test_get_actor_unchecked_mutate`
  - `registry.rs` (9 of 31): `test_register_and_get_actor`, `test_mutation_through_reference`, `test_try_get_returns_none_for_missing`, `test_try_get_returns_none_for_wrong_type`, `test_actor_ref_survives_registry_removal`, `test_deregister_actor_removes_only_requested_actor_and_retains_guard`, `test_actor_ref_survives_same_id_replacement`, `test_get_actor_unchecked_panics_on_type_mismatch`, `test_actor_entry_rejects_missing_and_mistyped_actors` (the synchronous case). Skipped (22): detached, owned and queued delivery (step 8), the thread-local test (the Java registry is an object), and checked access under queued delivery.
  - `access.rs` (1 of 11): the missing and wrong-type half of `test_actor_access_distinguishes_missing_wrong_type_and_busy`. Skipped (10): Rust borrow tracking, allocation lifetimes and unwinding, and the Python facade.
- Added:
  - an unregistered actor refuses to request; invalid lists, a limit on several instruments and a request with neither venue nor client send nothing and register nothing; a client lets a list span venues
  - `update_subscriptions` is refused
  - responses arrive while the actor is not running; a late response after a reset is dropped; an error in a historical hook is logged and the response still completes
  - the same seed gives the same request and group IDs; requests are logged only with `logCommands`
  - in `ActorRequestsTest`: `clear` returns pending requests but not groups, in order; a group ID is drawn only after the children pass; leaving a scope twice closes it once
  - typed lookup accepts a supertype
- Property (jqwik, `DataActorRequestPropertiesTest`, 500 tries): random requests, groups over the IDs seen so far (cleared ones included), partial and terminal responses (half of them failures) and resets, checked after every step against a model with no counters, in which a group is ready when all its children are complete. The checks: the envelopes `onDataResponse` saw, in order; the pending requests and groups, in order; the response handlers on the bus; the quotes received. In about half the runs a group notifies, in a quarter one fails, in a quarter a group holds a group, and in a third a group is refused for an unknown (cleared) ID.

## Strategy (step 7)

- `Strategy` extends `DataActor` with an order factory and the order commands. As upstream, submits and modifies go to the risk engine's queue (`RiskEngine.queue_execute`), and cancels and queries to the execution engine's (`ExecEngine.queue_execute`). In phase 2 the endpoints are stubs that record the commands; phase 3 replaces them with the engines.
- The order factory builds `MarketOrder`, `LimitOrder`, `StopMarketOrder` and `StopLimitOrder` from phase 1, with client order IDs from upstream's generator (`ClientOrderIdGenerator`: `O-{date}-{time}-{trader tag}-{strategy tag}-{count}`, from the clock's time).
- Step 7 lands as a `puma-model` PR for `OrderList` and then four PRs, 7a to 7d (decided 2026-12-28; see the steps table). Each lists its upstream tests before code starts.
- Left out of step 7: order emulation routing, execution algorithms, the OTO/OCO contingency manager and portfolio reads (phase 3), the position ID generator (phase 3, with the execution engine), and the Python bindings (step 8).

### Step 7a: order commands and ID generators

Behaviour (`messages/execution/{mod,submit,modify,cancel,query}.rs`, `generators/{client_order_id,order_list_id}.rs`):

- `TradingCommand` is a submit, submit list, modify, batch modify, cancel, batch cancel, cancel all, query order or query account. Each carries the trader, an optional client ID, the command ID, `tsInit`, and optional params, correlation ID and causation ID. All but `QueryAccount` carry a strategy and an instrument; asking `QueryAccount` for its instrument throws (`No instrument ID for command`).
- `SubmitOrder.fromOrder` takes the order's definition from its current fields (`Order.toInitEvent`), not from its first event.
- `SubmitOrderList` takes its instrument from the list, and refuses definitions that do not match the list's client order IDs in number and order. It does not call `OrderList.validate()`, as upstream; the strategy does that (7c).
- The generators count up from an initial count: `O-{date}-{time}-{trader tag}-{strategy tag}-{count}` and `OL-…`, in UTC to the second. The count does not restart when the second changes. `restoreCount` raises the count to the highest among given IDs with the same format and tags, and never lowers it.
- `ClientOrderIdGenerator` can leave out the hyphens, or give UUIDs, which do not advance the count.

Java shape:

- `io.pumatrader.common.messages.execution`: a sealed `TradingCommand` and nine records. Each has a constructor without the causation ID, as upstream's `new`. Batches copy their lists. `toString` is upstream's `Display`, with `RustDebug.optionId` for its `Some("V-001")` forms.
- Commands travel on the bus's typed channel for `TradingCommand.class`; the bus needs no change.
- `io.pumatrader.common.generators`: both generators share `SequenceIds`, where upstream repeats the code. UUIDs come from the seeded `UuidSource`.
- Counts are a `long`: one above `Long.MAX_VALUE` in an ID is ignored by `restoreCount`, where upstream reads up to `u64::MAX`.

Out of scope: `ExecutionReport` and the report commands in `report.rs` (phase 3), serialization (phase 6), and the position ID generator (phase 3).

Tests (25 ported, 3 skipped):

- `mod.rs` (4 of 7), in `TradingCommandsTest`: `trading_command_display_delegates_to_inner` (as the text of each command), `trading_command_accessors_report_the_inner_identity`, `trading_command_params_expose_the_inner_params`, `trading_command_instrument_id_panics_for_query_account`. Skipped: `trading_command_round_trips_each_variant` and `trading_command_rejects_unknown_type` (serialization), and `execution_report_order_with_fills_uses_inner_display`.
- `cancel.rs` (2 of 2): `test_cancel_all_orders_display` (2 cases) and `test_batch_cancel_orders_display`.
- `client_order_id.rs` (12 of 12) and `order_list_id.rs` (7 of 7). The tests of upstream's string buffer check the IDs instead.
- `msgbus/api.rs`: the trading command re-entrancy tests, listed in `msgbus.md`.
- Added: the text of each command with its optional values; `fromOrder` after an update; mismatched list definitions; batches copy their lists; the date format; `restoreCount` over mixed IDs, for both generators; seeded UUIDs.
- Property (jqwik, `IdGeneratorPropertiesTest`): over random start counts and clock steps, IDs never repeat, and a new generator that restores from them in any order continues where the first stopped.

### Step 7b: order factory

Behaviour (`factories/order.rs`):

- `OrderFactory` builds a strategy's orders, with its trader and strategy IDs, the clock's time, and IDs from the step 7a generators. The defaults are GTC, `TriggerType.DEFAULT` and all flags false.
- `build()` draws the client order ID, unless one was given, and the init event's ID before the order is checked. A refused order therefore uses up its number, as upstream. With an execution algorithm, the spawn ID is the order's own ID.
- `createList(orders, tsInit)` draws a list ID and writes it to each order and to its first event. It refuses no orders, or orders on more than one venue, before drawing the ID. It does not check for repeated IDs; `OrderList.validate()` does.
- `bracket()` gives the entry, the stop-loss and the take-profit, in that order. IDs are drawn in the order list, entry, stop-loss, take-profit. The entry is OTO, linked to both legs, and never reduce-only. The legs take the opposite side, the entry as parent, each other as linked order, and the contingency type (OUO by default). By default they are reduce-only, the take-profit is post-only, and the tags are `ENTRY`, `STOP_LOSS` and `TAKE_PROFIT`. Only the entry takes the expire time, and a market entry ignores it along with the emulation trigger.
- `restoreIdCounts(cache)` continues both counts from the highest matching IDs in the cache, whichever strategy owns the orders, and never lowers them.

Java shape:

- `io.pumatrader.common.factories`: `market(...)`, `limit(...)`, `stopMarket(...)`, `stopLimit(...)` and `bracket(...)` take the required values and return a builder for the rest, where upstream passes up to 18 positional arguments. A builder can be built more than once; each order takes new IDs.
- The factory writes an `OrderInitialized` and builds the order from it (`fromInit`), which runs each type's checks.
- The init event's ID comes from the seeded `UuidSource`, where upstream calls `UUID4::new()`.
- Brackets take the four order types of phase 1: a market, limit or stop-limit entry, a limit take-profit and a stop-market stop-loss. The types upstream also takes are refused as not supported yet; the others with upstream's message. Nothing acts on the links until the contingency manager (phase 3).
- `MutableOrder.setOrderListId` in `puma-model`, and order lists in the `Cache` (`cache.md`).

Out of scope: market-to-limit, if-touched and trailing stop orders; `factories/client.rs` and `factories/event.rs`.

Tests (40 ported, 12 skipped), in `OrderFactoryTest` and `OrderFactoryBracketTest`:

- IDs, counts and single orders (18): `test_order_factory_identity`, `test_generate_client_order_id`, `test_generate_order_list_id`, `test_set_client_order_id_count`, `test_set_order_list_id_count`, `test_reset_factory`, `test_restore_id_counts_continues_from_highest_cached_sequence` (4 cases), `test_restore_id_counts_never_lowers_counts`, `test_generate_client_order_id_with_uuids`, `…_with_hyphens_removed`, `…_with_uuids_and_hyphens_removed`, `test_market_order` (2 cases), `test_market_order_preserves_primary_exec_algorithm_metadata`, `test_limit_order`, `test_limit_order_with_post_only`, `test_limit_order_with_display_qty`, `test_stop_market_order`, `test_stop_limit_order`.
- Lists (2): `test_create_list_panics_on_mixed_venues`, `test_create_list_from_plain_orders`.
- Brackets (20): `test_bracket_order_with_market_entry`, `…_with_limit_entry`, `…_with_stop_limit_entry`, `…_sell_side`, `…_sets_contingencies`, `…_default_tags`, `…_custom_tags`, `…_custom_contingency_type`, `…_custom_client_order_ids`, `…_reduce_only_flags`, `…_reduce_only_overrides` (4 cases), `…_tp_reduce_only_disabled_for_each_tp_order_type` (the limit case) and `…_sl_reduce_only_disabled_for_each_sl_order_type` (the stop-market case), `…_default_post_only`, `…_expire_time_entry_only`, and the refusals of a missing take-profit price, a missing stop-loss trigger price, and an invalid entry, take-profit and stop-loss type.
- Skipped, for order types not ported (12): `test_market_if_touched_order`, `test_limit_if_touched_order`, `test_market_to_limit_order`, `test_trailing_stop_limit_order`, `test_bracket_order_per_leg_order_types`, `…_trailing_stop_limit_tp_forces_no_post_only`, `…_with_market_if_touched_entry`, `…_with_limit_if_touched_entry`, `…_with_limit_if_touched_tp`, `…_with_trailing_stop_market_tp`, `…_with_trailing_stop_limit_tp`, `…_panics_on_missing_tp_trailing_offset`.
- Added: defaults and every option of each builder; a refused order uses up its ID; the same seed gives the same orders; a builder used twice; an empty list, and a refused list draws no ID; the order of a bracket's IDs; the entry types that need a price; the types not supported yet; the legs' options.
- Property (jqwik, `OrderFactoryPropertiesTest`): over random orders, brackets, refused orders and clock steps, client order IDs and list IDs never repeat, and a new factory restored from a cache holding them continues at least past the highest.

### Step 7c: the `Strategy` core

**Status: built.**

Behaviour (`strategy/{config,core,mod}.rs`):

- `submitOrder` refuses an order that is not `INITIALIZED`, or whose ID is cached with an order that has left the local statuses (`Order denied: duplicate {id}`). It adds the order to the cache, publishes `OrderInitialized` on `events.order.{strategy}`, then sends `SubmitOrder`. An order cached with the same ID and still local is replaced.
- `submitOrderList` checks the statuses, the venue, repeated IDs, and that neither the list nor any order is cached, before it changes anything. Then it caches the list and the orders, publishes each `OrderInitialized`, and sends one `SubmitOrderList`. Orders with no list ID get a new one. A refused list uses up its ID, as upstream.
- `modifyOrder` needs a value that differs from the order's, or a quantity while an update is pending. A price needs a limit type and a trigger price a stop type. A closed or pending-cancel order is a warning. `modifyOrders` takes one instrument and no local orders, and throws where `modifyOrder` warns.
- Before an update or cancel is sent, the order is marked: `OrderPendingUpdate` or `OrderPendingCancel` is applied in the cache and published on the strategy's topic and the instrument's. Its causation ID is the command's ID. A local order is not marked. An invalid transition is a warning, and nothing is sent.
- `cancelAllOrders` sends one `CancelAllOrders`, whose correlation ID is its own command ID. With `strategyOnly` it cancels this strategy's open, in-flight and local orders one by one, in order of ID, filtered by side and client. It goes on after an error, and then throws them all, joined by `; `.
- `closePosition` and `closeAllPositions` submit market orders against the position, reduce-only by default. The quantity is rounded down to the size increment; if nothing is left, that is a warning. The instrument must be cached.
- An order event is logged, as a warning if it is a refusal, and passed to its own hook and then to `onOrderEvent`. Position events work the same way. Hooks run only while the strategy is running and its state has not changed since the event arrived.
- The order ID counts are restored from the cache at every start, before `onStart`.

Java shape:

- `Strategy` is the public face. `StrategyOrders` (package-private) holds the writable `Cache` and does every write, and `register` is final, so a subclass never sees the cache or a mutable order.
- The strategy ID is fixed when the strategy is built, because component IDs are final. It is the configured ID with the tag added, unless it already ends in it. With no ID it is `{ClassName}-{tag}`, and with no tag `{ClassName}-000`, upstream's first number. A second strategy without a tag is not numbered `001`, as upstream's trader does: it needs a tag. `change_id` and `change_order_id_tag` are not ported.
- `ComponentBase.beforeStart` runs just before `onStart`. `Strategy` overrides it as final.
- The strategy subscribes to its own two topics at registration, keeps them through a reset or fault, and drops them on dispose. Upstream's trader does this.
- `CloseOptions` and `OrderModification` replace upstream's positional arguments and tuple.
- Refused until they are built (phase 3): `manageContingentOrders`, emulated orders, and orders held by an execution algorithm. `externalOrderInstrumentIds` is left out until then. `omsType` is stored, but nothing reads it yet.

Differences from upstream:

- Orders are live, so one the strategy keeps shows what the submit and later events did to it.
- If a hook for one event type throws, `onOrderEvent` or `onPositionEvent` still runs.
- `logCommands = false` stops the logging of order commands. Upstream has the setting but logs them anyway.
- The largest market exit interval is 9,223,372,036,854 ms, because times are signed.

For phase 3, with the execution engine and algorithms, parts of upstream's submit that have no effect until then:

- It also refuses as duplicates an order the cache has marked as dispatched, one handed to an algorithm, and an algorithm's primary order that has been updated.
- It rescales the quantity of an algorithm's primary order to the instrument's size precision before caching it.

For phase 4, with the runtimes: whether a trader numbers strategies that have no tag, whether a reset of the strategy resets its order ID counts, and restoring saved strategy state.

Tests (70 of 189 ported):

- `config.rs` (12 of 13), in `StrategyConfigTest`. Skipped: `test_strategy_config_serialization`.
- `core.rs` (15 of 27), in `StrategyTest`: `test_strategy_core_new`, `…_new_without_configured_id_uses_the_unassigned_actor_id` (as `{ClassName}-000`), `…_new_applies_explicit_order_id_tag_to_strategy_id`, `…_new_uses_strategy_tag_when_order_id_tag_is_omitted`, the two rejections and their two panic forms, `…_new_checked_accepts_usable_order_id_tag`, `…_register`, `…_register_uses_order_id_tag_for_order_api_ids`, `…_order_api_creates_orders`, `…_order_api_generates_ids`, `…_order_api_creates_bracket_orders`, `…_actor_state_starts_unregistered`. Skipped: the eight `change_id` and `change_order_id_tag` tests, `…_register_rejects_configured_order_id_tag_with_separator` (the config is immutable), `…_order_api_creates_remaining_order_types` (`OrderFactoryTest` covers the ported types), `…_portfolio_api_returns_owned_reads` (phase 3) and `…_debug`.
- `mod.rs` (43 of 140), in `StrategyTest`, `StrategySubmitTest`, `StrategyModifyTest`, `StrategyCancelTest`, `StrategyCloseTest` and `StrategyEventsTest`:
  - General: `test_strategy_creation`, `test_strategy_registration`, `test_strategy_default_handlers_do_not_panic`, `test_start_restores_order_id_count_when_strategy_overrides_on_start`, and the four `test_query_*` tests.
  - Submit: `test_submit_order_rejects_retained_initialized_order_with_non_local_cached_order` (three of four cases), `…_replaces_active_local_cached_order`, `…_publishes_order_initialized_after_cache_insert_before_send`, `…_errors_when_strategy_not_registered`, `…_rejects_non_initialized_without_events`; `test_submit_order_list_publishes_order_initialized_after_cache_insert_before_send`, `…_create_list_branch_publishes_init_after_cache_insert`, `…_routes_optional_params_to_risk`, `…_rejects_mixed_venues_with_friendly_error`.
  - Modify: `test_modify_order_routes_non_emulated_orders_to_risk`, `…_routes_accepted_algorithm_order_to_risk`, `…_rejects_trigger_for_order_without_trigger` (two of three cases), `…_marks_order_pending_update_locally_before_send`, `…_returns_error_when_not_in_cache`; `test_modify_orders_marks_orders_pending_update_locally_before_send`, `…_returns_error_when_any_id_missing`; `test_late_modify_rejection_reaches_running_strategy_before_acceptance` (with the cache in place of the execution engine).
  - Cancel: `test_required_account_id_errors_when_missing_for_strategy_event`, `test_cancel_order_marks_order_pending_cancel_locally_before_send`, `…_returns_error_when_not_in_cache`; `test_cancel_orders_marks_orders_pending_cancel_locally_before_send`, `…_returns_error_when_any_id_missing`; `test_cancel_all_orders_without_strategy_only_sends_cancel_all_command`, `…_returns_all_errors_without_logging`, and with `strategy_only`: `…_sends_only_caller_strategy_cancels`, `…_filters_by_client`, `…_filters_by_side_and_preserves_params`, `…_continues_after_error_and_returns_error`, `…_cancels_order_submitted_in_same_handler`.
  - Close: `test_close_positions_retains_fee_dust` (the single and all cases, with quantities off the increment in place of a spot fee).
  - Events: `test_handle_order_event_logs_and_dispatches_rejection`, `…_skips_dispatch_when_stopped`, `test_handle_order_fill_voided_dispatches_to_specific_handler`, `test_handle_position_event_dispatches_to_handler`, `…_skips_dispatch_when_stopped`.
- `mod.rs`, for step 7d (70): every GTD timer, market exit and managed stop test ([sorted there](#step-7d-gtd-expiry-market-exit-and-managed-stop)).
- `mod.rs`, for phase 3 (14): the two `test_set_external_order_instrument_ids_*` tests; `test_dispatch_manager_actions_routes_every_action`, `test_contingent_manager_dispatch_precedes_user_handlers_and_is_idempotent` and `test_queued_amendment_leaves_contingencies_to_later_closing_update`; the seven tests of routing to the order emulator or an execution algorithm; `test_cancel_all_orders_without_strategy_only_delegates_local_routing_with_params`; and `test_cancel_order_updates_own_book_status_before_send`.
- `mod.rs`, skipped (13): Rust borrows and macros (`test_strategy_native_methods_are_available_on_strategy_type`, the two `…_returns_error_when_cache_already_borrowed`, `test_component_start_dispatches_strategy_before_actor`, `test_strategy_behavior_does_not_require_native_core_access`, `test_nautilus_strategy_macro_forms`); IDs that cannot differ or be missing here (`test_submit_order_uses_stored_strategy_id_when_actor_id_diverges`, `test_on_start_errors_when_strategy_id_is_not_set`); types not ported (`test_handle_position_event_skips_dispatch_for_adjusted`, the two trailing stop tests); `test_submission_persistence_failure_does_not_block_dispatch` (no cache database); and `test_modify_order_honors_mark_order_pending_update_override` (marking cannot be overridden).
- `api.rs` (6) and `binding.rs` (3): not ported. `OrderFactoryTest` and `OrderFactoryBracketTest` cover the order API, the portfolio API comes in phase 3, and bindings are Rust's.
- Added: the settings and orders that are refused; a refused list changes nothing but the list count; an order the strategy keeps; the default close options and each override; the topics through reset and dispose; a throwing hook; the same session with the callback queue on (`StrategyQueuedDeliveryTest`).
- Property (jqwik, `StrategyPropertiesTest`): random submits, modifies, cancels and venue events. After each step the cache's statuses match its indexes, every marked order has exactly one command with its causation ID, and two runs with one seed give the same log.

### Step 7d: GTD expiry, market exit and managed stop

**Status: built.**

GTD expiry, with `manageGtdExpiry` (`GtdExpiry`):

- After a GTD order is submitted, alone or in a list, the alert `GTD-EXPIRY:{order ID}` is set for its expire time. When it fires, the order is canceled. An order that has already expired is canceled at once.
- The timer is canceled when a cancel command is sent for the order alone, and when an event leaves the order closed, in any state of the strategy.
- While the strategy runs, a refused cancel, or a voided fill that reopens the order, sets the timer again if there is none. A rejected cancel of an expired order is sent again; a denied one only warns, because it would be denied without end.
- A start sets the timers of the strategy's open GTD orders, or cancels those that have expired, before `onStart`. A plain stop keeps the timers. One that fires while the strategy is stopped does nothing, and a resume does not make up for it.
- `cancelGtdExpiry` cancels an order's timer by hand, so the strategy no longer cancels that order when it expires (added in step 8b).

Market exit (`MarketExit`):

- `marketExit()` runs `onMarketExit`, then, by instrument in sorted order, cancels the strategy's orders and closes its positions. The closing orders carry the tag `MARKET_EXIT` and the config's time in force and reduce-only flag. An error is logged and the exit goes on.
- The timer `MARKET_EXIT_CHECK:{strategy ID}` checks every `marketExitIntervalMs`. While any order is open, in flight or local, it waits. If only positions are left, it closes them again, except those smaller than the size increment. The check numbered `marketExitMaxAttempts` ends the exit with a warning that counts what is left.
- At the end `postMarketExit` runs, and the strategy stops if a stop was waiting. `cancelMarketExit()` ends the exit without that hook and drops the waiting stop.
- During an exit, an order that is neither reduce-only nor tagged is denied with the reason `MARKET_EXIT_IN_PROGRESS`: cached, then published as initialized and denied. One such order denies its whole list, order by order. The other denial reasons come with the risk engine.

Managed stop, with `manageStop`:

- `stop()` on a running strategy starts an exit, or waits for the one running, and returns while the strategy still runs. This holds for `ComponentRegistry.stop` too.
- The stop goes ahead at once if the exit cannot start, or if `onMarketExit` cancels it.

In `puma-common`: `ComponentBase.defersStop` runs first in `stop()` and can put it off. `DataActor.beforeTimeEvent` runs before `onTimeEvent`, which still receives the managed timers' events, as upstream. `Strategy` makes both final.

Differences from upstream:

- `stop()` itself is managed. Upstream has a second, managed stop that only its trader calls.
- If `onMarketExit` throws a `RuntimeException`, it is logged and the exit goes on. Upstream protects only `postMarketExit`.
- A `stop()` from `postMarketExit` stops at once, where upstream starts another exit.
- Without the callback queue, a hook can end the exit inside any of its commands. The exit checks for that before each further step.
- Every stop that goes ahead ends the exit. Upstream leaves it, and its timer, if the strategy was not running (for example degraded).
- A reset, fault or dispose cancels the managed timers and the exit. Upstream's strategy does this only for a backtest reset and a forced stop.

For phase 4, with the trader: a forced stop at shutdown, stopping actors after the last strategy has stopped, and the market exit command sent over the bus.

Tests (65 of 70 ported), in `StrategyGtdTest` and `StrategyMarketExitTest`, with the two config tests in `StrategyConfigTest`:

- Ported in part: `test_market_exit_cancels_active_local_orders_before_finalizing`, for an initialized order; the emulated and released ones wait for the order emulator. The "retry" cases of `test_close_positions_retains_fee_dust`, left over from 7c, are ported here.
- For phase 3 (2), with the emulator: `test_handle_cancel_rejected_does_not_restore_emulated_order` and `test_market_exit_canceled_emulated_order_cannot_release_to_risk`.
- Skipped (3): `test_market_exit_orders_use_the_config_from_before_the_hook` (the config is immutable), `test_route_time_event_is_idempotent_when_callback_forwards` and `test_route_time_event_deduplicates_overridden_managed_handlers` (user code cannot route a managed timer).
- Added: a stop inside each hook, with the callback queue on and off; an engine that answers inside each command; a timer that cannot be set; hooks and stops that throw; stop, resume, restart, reset, fault and dispose with timers set; and denied lists.
- Property: `StrategyPropertiesTest` now also submits GTD orders, moves the clock, opens positions, and starts and cancels exits, stops and resumes. No closed order keeps a timer, the exit's timer exists exactly while the exit runs, and every exit ends.

## Determinism test (step 9)

**Status: built**, in `puma-testkit`. This was the last step of phase 2.

- `ReplaySession` runs the session on `TestClock`: instruments loaded, components started, a seeded random walk of quotes with timers between them, then a stop with a market exit. It takes the components from its caller, because the testkit's main code may not use `puma-trading`. Each gets its own clock, as an actor is its clock's default timer handler. The phase 4 parity harness will build on it.
- `StubVenue` stands in for the risk engine, the execution engine and the exchange. It fills orders against the last quote, sometimes in parts, and refuses some. It is a source of events, not a model of a venue: phases 3 and 4 replace it.
- `EventLog` is the bus tap and the log sink. It writes each publish, send, response and log line with a number and the time.
- `CanonicalText` writes every field of a message, where `toString` follows upstream and leaves some out (`OrderFilled` has no event ID). It keeps the iteration order of collections, so an unstable order shows, and refuses a type it has no rule for.

Tests:

- `DeterminismReplayTest` runs two strategies on three instruments, with the callback queue off and on. 100 runs with one seed give identical bytes, and another seed gives another log.
- The same session in other JVMs, with three kinds of identity hash (`-XX:hashCode`), gives the same bytes too. One JVM keeps its enum hash codes and the order of its `Set.of` sets for as long as it lives, so 100 runs in it cannot show a dependence on them.
- The session must contain every command, order event and position event it is meant to cover, so it cannot shrink unnoticed.
- `EventLogTest` covers the text form.
- Not covered: data requests and their responses, and Python strategies, which `PythonSessionTest` runs on their own.

## Settled before step 7c

Decided on 2026-12-29, from upstream at `3bc9d273`. Order of work: read-only orders and positions (built), the callback queue (built), then 7c.

### Queued callbacks

**Status: built**, and off by default. No runtime turns it on yet (phases 4 and 5).

Upstream enters `QueuedCallbackScope` for the whole of a backtest's `run` and `end` (`crates/backtest/src/engine.rs`) and of a live run (`crates/live/src/node/mod.rs`). Neither crate is in the sparse checkout. Queueing decides which order a strategy sends first, so it can change fills and is part of parity.

- The kernel owns one callback queue. Direct delivery is the default; the backtest and live runtimes turn queueing on and drain the queue between engine steps (phases 4 and 5).
- Only callbacks into actors and strategies are queued. Engines still handle bus messages synchronously.
- Callbacks run in order of publication, then of arrival. A handler that comes after a nested publish joins its own, earlier publication, so the queue inserts by that key; appending to an `ArrayDeque` is not enough.
- One callback finishes before the next starts, and callbacks queued meanwhile wait their turn.
- An entry is bound to the component's registration and lifecycle generation. If the component was removed or replaced, the entry is dropped. If its lifecycle has changed since, its hooks are skipped, but internal work that applies in every state (cancelling GTD timers) still runs.
- Upstream's limit on deliveries in one chain (1,048,576) is kept, to end a run that feeds itself, and so is its limit of 65,536 pending callbacks, counting the running one (added on 2026-12-30). Its borrow checks and memory accounting are not ported.

Java shape:

- `CallbackQueue` (in `common.msgbus`) belongs to the kernel, which passes it to the `MessageBus`. `setQueued` turns it on or off, and is refused while callbacks are pending or a publication is open. `drain(budget)` runs up to that many callbacks and returns whether any are left. It is refused inside a publication or another drain.
- `ComponentBase.deliver` binds a message to the component's registration and lifecycle count, and queues it. `DataActor`'s bus handlers and its default timer handler go through it. A timer with its own callback runs at once, as upstream. The public `handle*` methods stay direct.
- Data and timer hooks are skipped if the component is not running, or its state changed after the message arrived, even if it is running again. Responses are delivered in any state, unless the request was cleared.
- The binding starts with the `ComponentRegistry`: removing, replacing or registering a component again drops what is queued for it. What arrives after a removal is logged (`Actor X not found for quote handling`) and not queued. A component that was never in the registry is delivered to as usual.
- Going over a limit does not throw where it happens. The queue takes and runs nothing more, and `drain` throws `CallbackQueueException` with upstream's message until `clear()`.
- **Difference from upstream:** an `Error` that escapes a publication fails the queue, as a Rust panic does. A `RuntimeException` does not, because the publisher may handle it. Anything that escapes a callback itself fails the queue. Hook exceptions never do, because `DataActor` logs them.

Tests:

- `CallbackQueueTest`: 13 tests taken from `dispatch.rs`, two of which cover two upstream tests each, and three added ones. `CallbackQueuePropertiesTest` is upstream's `prop_delivery_follows_publication_order_for_every_drain_budget`.
- `DataActorQueuedDeliveryTest`: from `actor/tests.rs`, `test_queued_delivery_runs_route_handlers_at_the_drain`, `…_reserves_nothing_for_a_missing_actor`, `…_skips_the_hook_after_a_lifecycle_change`, `…_runs_a_response_in_publication_order`, `…_drops_a_response_for_a_cleared_request` and `test_reentrant_signal_publication_preserves_callback_order` (with quotes); from `registry.rs`, the registration half of `owned_delivery_waits_for_access_and_cancels_same_allocation_registration`; and four added ones.
- Skipped from `dispatch.rs`: byte accounting and storage reuse; reserved, cancelled and busy slots; Rust borrows, destructors and thread exit; Python; and chains carried through queued data and trading commands, which come with the engines' command queues (phase 3).
- Skipped from `actor/tests.rs`: `test_queued_delivery_charges_the_payload_heap` (byte accounting) and `test_queued_delivery_restores_running_state_when_a_stale_delivery_unwinds` (needs indicators), and the bar warm-up tests (phase 8).

### Read-only orders and positions

**Status: built.**

Upstream gives strategies owned copies (`CacheApi`). Here the cache returns its live instances, so the types must keep user code from changing them.

- `Order` is read-only. `apply`, the seven setters, `fromInit` and `fromEvents` are on `MutableOrder`, which the engine and the cache use. `Position` is split the same way, into `Position` and `MutablePosition`.
- `OrderFactory` and its builders return `Order`, not the four order classes, which are mutable. `createList` takes `Order` and sets the list ID on the `MutableOrder` behind it. Read-only cache results alone would not be enough, because a strategy keeps the order it built, which can be the instance the cache holds.
- `ComponentBase.cache()` returns `CacheView`.
- This guards against mistakes, not against a deliberate cast.
- Tests: `ReadOnlyStateTest` (ArchUnit) fails if a public or protected method of `CacheView`, `OrderFactory`, its builders, `ComponentBase` or an actor returns a mutable type or `Cache`, even inside a list. `CacheLiveViewTest` pins that an order or position read earlier shows a later fill.
- `Strategy` adds its orders to the cache through the package-private `StrategyOrders` ([step 7c](#step-7c-the-strategy-core)).
- **Difference from upstream:** an order or position that a strategy keeps goes on updating, where upstream's copy stays as it was when read. This avoids a copy on every read. A strategy that needs old values must save them.

### When a strategy throws

**Status: built**, for `DataActor` (6c) and the order and position hooks (7c).

- A `RuntimeException` from an event hook is logged at `ERROR` and the run continues, in backtest and live. Upstream does the same with a returned error or a Python exception.
- An `Error` propagates and ends the run, as a Rust panic does upstream.
- A failure in `onStart` propagates, and aborts a backtest.
- A setting to stop on a strategy error, off by default, can come with the runtimes.

## Decisions

Approved on 2026-12-25:


- One routing structure on the bus, with a channel per message type, instead of upstream's typed and `Any` paths (above).
- Logging through the SLF4J API with clock timestamps, and no other port of `logging/`.
- The actor in three steps, 6b to 6d, with the data commands first; custom data, books, instrument status and close, and options messages deferred (above).
- Components take a seeded `UuidSource` at registration, owned by the kernel, for every UUID they mint (step 6c).
- Typed actor lookup lives in the 6a `ComponentRegistry`, not in a second actor registry; upstream's checked access is not ported (step 6d).
- Market data types as phase 2 step 2, with their own spec. The plan's phase 1 listed instruments, orders, events and positions but not market data, which the bus, cache and actors need.
