# Spec: cache

Phase 2, step 5a (instruments and market data) and step 5b (orders, positions and their indexes, [below](#step-5b-orders-and-positions)). Module: `puma-common`, package `io.pumatrader.common.cache`.
Upstream: `crates/common/src/cache/` at `3bc9d273` (37,807 lines, of which `tests.rs` is 20,528 and `mod.rs` 8,375). This spec refines the cache section of [`kernel.md`](kernel.md).

## Rust sources

| Source | Lines | Port in 5a |
| --- | --- | --- |
| `mod.rs` | 8,375 | `Cache`: currencies, instruments, the general store, quotes, trades, bars, mark, index and funding prices; `price`; `reset`, `dispose` |
| `bounded.rs` | 338 | `BoundedDeque`: newest first, evicts the oldest at capacity |
| `config.rs` | 412 | `CacheConfig`: `data_capacity`, `bar_capacity`, `drop_instruments_on_reset` and their validation |
| `error.rs` | 262 | the currency and instrument lookup messages |
| `api.rs` | 2,149 | `CacheApi`, the borrow-safe read surface, becomes the read-only `CacheView` interface |
| `view.rs` | 66 | the same: in Java a read-only interface, not a shared `RefCell` |
| `fifo.rs` | 867 | `FifoCache` and `FifoCacheMap`, bounded first-in first-out sets and maps (the actor warmup buffer uses the map in step 6) |
| `quote.rs` | 564 | `QuoteCache`: the last quote per instrument, merging partial venue updates (adapters, phase 5) |
| `index.rs`, `filter.rs` | 293 | step 5b: the order and position index and filtered queries |
| `position.rs` | 687 | position snapshots: phase 3, with the execution engine that takes them |
| `refs.rs` | 706 | none: `Ref` and `RefMut` borrow wrappers for accounts, orders and positions have no Java counterpart |
| `database.rs`, `purge.rs` | 2,560 | out of scope (below) |

## Behaviour

### Configuration

- `CacheConfig(dataCapacity, barCapacity, dropInstrumentsOnReset)`, defaults 10,000, 10,000 and true. Each capacity is in `[1, 1_000_000]`. A capacity out of range throws `IllegalArgumentException` with upstream's `ConfigError` text: "invalid data_capacity: must be in range [1, 1000000], was 0". When both are out of range: "multiple config validation errors: invalid data_capacity: …; invalid bar_capacity: …". A `BoundedDeque` checks its own capacity the same way: "invalid usize for 'capacity' not in range [1, 1000000], was 0".
- The persistence fields (encoding, key prefixes, buffering, `save_market_data`, `market_data_types`, `persist_account_events`) join with the database in phase 6.

### Currencies and instruments

- `addCurrency(currency)` keeps the first definition for a code. A repeat is a no-op.
- `addInstrument(instrument)` adds its base, quote, settlement and strike currencies (each through `addCurrency`), then stores the instrument, replacing any with the same ID.
- `currency(code)` and `instrument(id)` return the value or null. `tryCurrency` and `tryInstrument` throw `IllegalStateException` with upstream's messages: "currency not found in cache: BTC", "instrument not found in cache: BTC-PERPETUAL.DERIBIT".
- `instrumentIds(venue)` (venue may be null for all), `instruments(venue, underlying)` (underlying may be null), `instrumentsByParent(venue, root, instrumentClass)` (underlying equals the root and the class matches), and `currencies()`.

### General store

- `add(key, value)` stores bytes under a string key. The key must be a valid string (`check_valid_string_utf8`; non-ASCII is fine), the value must not be empty, and the prefix `position_oms:` is reserved: "Cache key prefix position_oms: is reserved for position OMS metadata".
- `get(key)` validates the key and returns the value or null. `generalKeys()` lists the keys.
- The store copies the bytes on `add` and on `get`, so a caller can never change a stored value.

### Market data

- Quotes, trades, mark prices, index prices and funding rates are kept per instrument, and bars per bar type, **newest first**, each history bounded by its capacity (`dataCapacity`, or `barCapacity` for bars). At capacity the oldest entry is evicted.
- `addQuote`, `addTrade`, `addMarkPrice`, `addIndexPrice` and `addFundingRate` push to the front with no timestamp check: two quotes with the same timestamp are both kept. The batch forms (`addQuotes`, `addTrades`, `addFundingRates`) add each in order and reject an empty list with `IllegalArgumentException` ("the 'quotes' list was empty"; upstream's message also names the Rust slice type).
- **Bars** (`addBar`, `addBars`): a bar newer than the front (by `ts_event`) is pushed; an older one is skipped; one with an equal `ts_event` replaces the front for a time bar, and is pushed for any other aggregation (tick, volume, value, Renko). `addBarHistorical` instead inserts the bar at its place by `ts_event`, so older history fills in behind; a time bar with an equal `ts_event` replaces that entry.
- Queries, for each kind: the latest (`quote(id)`, `trade`, `bar(barType)`, `markPrice`, `indexPrice`, `fundingRate`) or null; one at an index from the newest (`quoteAtIndex(id, 0)` is the latest) or null; the whole history as an unmodifiable list, or null when there is none; `quoteCount`, `hasQuotes` and the same for every kind.
- `barTypes(instrumentId, priceType, aggregationSource)` filters the cached bar types (the first two may be null). `marketDataInstrumentIds()` lists the instruments with any market data, with or without an instrument definition.

### Price

`price(instrumentId, priceType)` returns, or null when there is nothing cached:

- `BID` and `ASK`: the latest quote's side. `LAST`: the latest trade's price. `MARK` and `INDEX`: the latest mark or index price.
- `MID`: null when either side is a sentinel (`PRICE_UNDEF` or `PRICE_ERROR`). Otherwise, for quote precision `p` below 9, the exact midpoint `(bid + ask) / 2` at precision `p + 1`. At `p = 9`, where `p + 1` is out of range, the midpoint at precision 9 rounded half to even. All in `long` raw arithmetic, as upstream's `i128` path. Upstream also truncates raws with digits beyond the precision; a Java `Price` cannot hold one.

### Reset and dispose

- `reset()` clears the general store and all market data. With `dropInstrumentsOnReset` (the default) it also clears currencies and instruments. `dispose()` resets.

### Order of results (determinism)

Upstream's list queries (`instrument_ids`, `instruments`, `instruments_by_parent`, `currencies`, `general_keys`, `bar_types`, `market_data_instrument_ids`) iterate hash maps, so their order is arbitrary. Java returns them **sorted**: instrument IDs by `InstrumentId` order, currencies by code, keys by string, bar types by their string form. NautilusTrader's Python cache already sorts `instrument_ids`. A history (quotes, bars) stays newest first, as upstream.

### Read-only view and threads

- Components read the cache through the **`CacheView`** interface: every query above, no `add`, `reset` or `dispose`. `Cache` implements it, and the kernel hands components the `CacheView`. This replaces upstream's `CacheApi` and `CacheView` over a shared `RefCell`; Java needs no borrow checks, because one thread owns the cache.
- Like the bus, the cache binds to the first thread that uses it and checks every call after that with an `assert`.
- Lookups return `@Nullable` values rather than `Optional`, so the hot reads (`quote`, `price`) allocate nothing. The Python bindings (step 8) map null to `None`.

### Memory and allocation

- `BoundedDeque` is a ring buffer that grows on demand up to its capacity, doubling from 16. Upstream reserves the full capacity on creation (`VecDeque::with_capacity`, 10,000 entries per instrument and kind). The behaviour is the same, and an instrument with few updates stays small.
- `addQuote`, `addTrade`, `addBar` and the latest-value reads allocate nothing once a history has reached its capacity or stopped growing. `price(MID)` allocates the returned `Price`.

### FIFO caches and the quote cache

- `FifoCache<T>(capacity)`: a set that evicts the oldest entry at capacity. `add` and `insert` (which reports whether the entry is new) do not refresh an existing entry's position; `remove` frees its slot.
- `FifoCacheMap<K, V>(capacity)`: the same as a map. Updating a key keeps its eviction position. `iter` and `drain` go oldest first.
- Upstream fixes the capacity as a const generic. In Java it is a constructor argument, checked to be positive.
- `QuoteCache`: the last quote per instrument. `process(id, bid, ask, bidSize, askSize, tsEvent, tsInit)` fills each null field from the cached quote, throws "Cannot process partial quote for {id}: missing bid_price and no cached value" (and the same for the other fields) when there is none, stores the result and returns it.

### Out of scope

- Orders, positions, the order and position indexes, integrity checks, and unrealized PnL (which needs positions): step 5b.
- `InstrumentStatus` and `InstrumentClose`: the types join with the Deribit live adapter in phase 5 (see `data.md`), and their cache paths with them.
- `market_order_price` (the reference price for a market order): with the risk engine in phase 3, which calls it.
- The database backing, persistence, loading, snapshots and restore (phase 6); purge (phase 5 or 6); accounts (phase 3); order books and own order books (phase 4); synthetic instruments, Greeks, yield curves, exchange rates, custom data and DeFi (phase 7 or 8).

## Java shape

- `CacheConfig` (record, validates), `Cache` (final class), `CacheView` (interface), `BoundedDeque<T>` (package-private).
- `FifoCache<T>`, `FifoCacheMap<K, V>`, `QuoteCache` (final classes).
- Maps keyed by `InstrumentId`, `BarType` and currency code are `HashMap`s, read by key only. No list query iterates one without sorting (CLAUDE.md).

## Upstream tests to port

Counted by test function; an `rstest` with cases is one test.

| File | Tests | Ported | Skipped |
| --- | --- | --- | --- |
| `tests.rs` | 507 | 74 (`CacheTest`, listed below) | 65 in 5a's subjects, below; the rest are step 5b's (orders, positions) or out of scope |
| `bounded.rs` | 12 tests, 2 properties | all (`BoundedDequeTest`), the properties with jqwik | |
| `fifo.rs` | 30 tests, 2 properties | all (`FifoCacheTest`, `FifoCacheMapTest`), the reference-model properties with jqwik | |
| `quote.rs` | 16 | 15 (`QuoteCacheTest`) | `test_clone` (Rust `Clone`) |
| `config.rs` | 12 | the 6 capacity tests and the defaults (`CacheConfigTest`) | 5 on encoding, market data types and serde (phase 6) |
| `refs.rs` | 18 | | all: Rust borrow wrappers |

**Ported from `tests.rs` (74):** general store (3: `add_general_when_value`, `get_general_when_empty`, `add_and_get_general_when_key_is_non_ascii`); currencies and instruments (13: `currency_when_*`, `try_currency_when_*`, `instrument_when_*`, `try_instrument_when_*`, `instruments_when_*`, `instruments_by_parent_*` ×3); quotes and trades (14: the `_when_empty` and `_when_some` tests, `add_quotes_*` and `add_trades_*` capacity, indexing and same-timestamp); bars (16: `bar_when_*`, `bars_when_*`, the newer, older, equal-timestamp, historical, capacity, batch and same-timestamp tests for time, volume and Renko bars); mark, index and funding (12, including `price_updates_at_index_most_recent_first` and `index_price_lookup_is_independent_of_bar_closes`); price (6: `price_when_empty`, `price_when_some`, `price_mid_matches_decimal`, `price_mid_uses_exact_decimal_midpoint`, `price_mid_at_precision_ceiling` at 9, `price_mid_rejects_sentinel` without the precision-255 `ERROR_PRICE` case, which a Java `Price` cannot hold); lifecycle and config (8: `new_rejects_zero_*`, `try_new_returns_invalid_capacity`, `reset_when_empty`, `dispose_when_empty`, `reset_honors_drop_instruments_on_reset`, its order count part with step 5b); the read surface (2: `cache_api_market_data_history_introspection` and `cache_api_empty_read_surface_returns_empty`, their market data parts, against `CacheView`); `market_data_instrument_ids_include_undefined_instruments` (its book, status, close and Greeks parts with their phases).

Upstream's fixtures use FX and CME instruments (`AUD/USD.SIM`, `ESZ21`). The ported tests use the same IDs where only the ID matters, and Deribit perpetuals, futures and options where an instrument is needed, as in phase 1.

**Skipped from `tests.rs` in 5a's subjects (65):** DeFi pools (20); unrealized PnL, which needs positions (19, step 5b); the order and position index and filter tests (8, step 5b); database, persistence and Rust borrow tests (9); the DeFi token currency test (1); instrument status and close (6, phase 5); `price_mid_truncates_noncanonical_raw` and `price_mid_large_high_precision_raw` (2: a Java `Price` cannot hold a noncanonical or 128-bit raw).

## Properties (jqwik)

- `BoundedDeque` against a list model: length never exceeds capacity, and the deque holds the latest items newest first (upstream's two proptests), plus `insert` and `replace`.
- `FifoCache` and `FifoCacheMap` against reference models (upstream's two proptests).
- Bars: after any sequence of `addBar` calls the history is strictly newest first by `ts_event` for time bars; after `addBarHistorical` it is newest first.
- `price(MID)` equals `(bid + ask) / 2` computed in `BigDecimal` (test code only), rounded to the result precision half to even.

## Benchmark (JMH)

`CacheBenchmark` in `puma-common/src/jmh`, with the `gc` profiler (`./gradlew :puma-common:jmh -Pjmh.includes=CacheBenchmark`). Each history is full (capacity 1,000), and calls rotate over 1 or 1,000 instruments. Baseline on the development machine (Apple silicon, Java 25, 3 iterations):

| Benchmark | 1 instrument (ns/op) | 1,000 instruments (ns/op) | B/op |
| --- | --- | --- | --- |
| `addQuote` (full history, evicts the oldest) | 6.3 | 16.7 | 0 |
| `quote` | 4.6 | 11.4 | 0 |
| `price(BID)` | 5.2 | 12.1 | 0 |
| `price(MID)` | 8.0 | 19.7 | 24 (the returned `Price`) |
| `addBar` (same `ts_event`, replaces the latest) | 42.2 | 66.1 | 0 |

`addBar` is dominated by hashing the `BarType` key (nested records). That is fine at bar rates; if it shows up later, `BarType` can cache its hash.

## Oracle

None in this step. The wheel exposes the Rust cache to Python but without `add_quote`, `add_trade`, `add_bar` or `add_instrument`, so it cannot be fed market data directly. The behaviour is pinned by the ported upstream tests. The cache's effect on fills and PnL is covered by `parityTest` from phase 4.

## Step 5b: orders and positions

Step 5b adds orders, positions and the indexes the engines query. Upstream's order and position code in `mod.rs` is about 6,400 lines, and most of it serves later phases: loading and rebuilding from a database, purging, snapshots, accounts and own order books. Step 5b ports the part a backtest engine needs in memory. Everything else is listed under "Out of scope in 5b" with the phase that brings it.

### Behaviour: orders

- `addOrder(order, positionId, clientId, replaceExisting)`. Without `replaceExisting`, a client order ID already cached throws "Key {id} already in map `orders`" (upstream's `check_key_not_in_map`). The order goes into the index by venue, instrument, strategy, account (when it has one), exec algorithm and exec spawn, and into the status buckets (`indexOrderStatus`): active local, open, closed, emulated (an emulation trigger and not closed) and in flight. A position ID links the order to the position (`order_position`, `position_orders`, the position's strategy and venue). A client ID is remembered per order.
- **Venue order IDs.** The index maps each client order ID to its current venue order ID and each venue order ID back to its client order ID. A venue order ID belongs to one client order. Claiming one that another order owns throws `VenueOrderIdOwnershipException` naming both orders, and the cache is left unchanged. On add, every venue order ID in the order's history is checked first and then registered as an alias, so a replaced venue ID still finds its order. `addVenueOrderId(clientOrderId, venueOrderId, overwrite)` refuses to move a client order to a different venue ID unless `overwrite` is set, with upstream's "Existing {v} for {c} did not match the given {v2}" message.
- **`updateOrder(event)`** finds the order by client order ID, or by the event's venue order ID when the client ID is unknown. It applies the event, then refreshes the indexes: the venue order ID (overwriting only on `OrderUpdated`), the status buckets, pending cancel and the account index. A Java order's `apply` changes nothing when it throws, so there is no snapshot copy; the venue order ID ownership check runs before `apply` on the ID the event carries, so a conflict leaves the order unchanged. An unknown order throws "Order not found: {id}".
- **Pending cancel (local).** `updateOrderPendingCancelLocal(order)` marks an order; a closed order, or a cancel denied or rejected with no cancel command left pending, is unmarked.
- **Replacing an order** (`addOrder` with `replaceExisting`, and `replaceOrder`) keeps the cached instance's place, removes the old order's index entries that the new state no longer has (filters, status buckets, position links that no fill backs), then indexes the new state. Venue ID conflicts are checked before anything changes.
- Queries take optional filters: venue, instrument, strategy, account, and for order lists, side. A filter that matches nothing gives an empty result. `clientOrderIds`, `clientOrderIdsOpen` and the other ID queries, `orders`, `ordersOpen`, `ordersClosed`, `ordersEmulated`, `ordersInflight`, `ordersActiveLocal`, their counts and `has…` forms, `ordersForPosition`, `order`, `tryOrder`, `orderExists`, `isOrderOpen` and the other status checks, `clientOrderId(venueOrderId)`, `venueOrderId(clientOrderId)`, `clientId(clientOrderId)`, `strategyIdForOrder`, `positionId(clientOrderId)`, `positionForOrder`, `strategyIds`, `execAlgorithmIds`, `ordersForExecAlgorithm`, `ordersForExecSpawn` and `execSpawnTotalQuantity`, `…FilledQty` and `…LeavesQty` (with `activeOnly`).

### Behaviour: positions

- `addPosition(position, omsType)`. An `UNSPECIFIED` OMS type resolves to `NETTING` when the position ID is `{instrument}-{strategy}` (upstream's `resolve_position_oms`). The cache keeps the OMS type per position (`omsType(positionId)`) and writes it to the general store under `position_oms:{id}` as upstream's JSON (`"NETTING"`), which is why `add` reserves that prefix. Adding a position indexes it by venue, instrument, strategy and account, links its opening order, and files it as open or closed. Adding a position ID already cached replaces it in place (a netting reopen), moving the account index if the account changed.
- `updatePosition(position)` refiles it as open or closed. An unknown position throws "Cannot update position {id}: not found in cache".
- `updatePositionFromFill(positionId, fill)` applies the fill to the cached position with `MutablePosition.apply`, which already reports a duplicate fill as ignored, and refiles it. A fill without a position ID takes the given one. A rejected fill leaves the position unchanged.
- Queries mirror the order queries, with side for positions: `positionIds`, `positionOpenIds`, `positionClosedIds`, `positions`, `positionsOpen`, `positionsClosed`, counts and `has…`, `position`, `tryPosition`, `positionExists`, `isPositionOpen`, `isPositionClosed`, `strategyIdForPosition`, `omsType`.

### Behaviour: unrealized PnL

`calculateUnrealizedPnl(position)` returns zero in the settlement currency for a flat position. Otherwise it values the position at its exit price, taking the first valid source in this order: the latest quote's bid (long) or ask (short); the mark price; the last trade; then the newest bar close across the instrument's bar types (latest `ts_init` first, then the position's exit side, mark, last, mid, the other side, then bar type; index bars never count). A price is valid when it is not a sentinel and is positive, or is zero or negative where the instrument allows it and notional does not divide by price (inverse and option rules from `InstrumentClass`). A quote side at zero needs a positive size. With no valid source it returns null. It needs `Position.allowsNegativePrice()`, which upstream records from the instrument when the position opens: step 5b adds that field to the Java `Position` (`puma-model`), with its test.

### Order of results

Order and position lists are sorted by client order ID and position ID, as upstream sorts them. ID sets are returned sorted too, extending the 5a decision. The index itself uses hash maps and sets, which never reach output unsorted (`DeterminismTest`).

### Java shape (5b)

- `Cache` gains the write side above, and `CacheView` the queries. The cache returns its live `Order` and `Position` instances: no copies, as upstream hands out references. Only the cache changes them, through `updateOrder` and `updatePositionFromFill`; and the types enforce it: `CacheView` returns read-only `Order` and `Position`, while `Cache`'s write methods take and return `MutableOrder` and `MutablePosition` ([`kernel.md`](kernel.md#read-only-orders-and-positions)). `updateOrderPendingCancelLocal` takes an `Order`, because it only reads the ID.
- `CacheIndex`, package-private, holds the maps and sets, with `clear()`. `reset()` clears orders, positions and the index too.
- `VenueOrderIdOwnershipException extends IllegalStateException`, with the venue order ID and the two client order IDs.
- Upstream's four optional filter arguments (venue, instrument, strategy, account) become one `QueryFilter` record, with `QueryFilter.ALL`, factories (`venue(…)`) and withers (`andInstrument(…)`). The side stays a separate nullable argument.
- `updateOrder`: upstream applies the event to a copy, checks the copy's venue order ID and commits. A Java order applies in place and is unchanged when `apply` throws, so the cache first works out the venue order ID the event will leave (an accept's; an update's when it has one; a fill's unless the fill names one of the order's historical IDs; otherwise the current one), checks its ownership, then applies. An assertion checks the prediction after `apply`.
- `replaceOrder` compares the new position ID with the replaced instance's. Because the cache holds live instances, a caller may change the cached order and pass it back, so for the same instance the index's link stands in for the prior position ID.
- Errors upstream only logs (a forward venue order ID mismatch in `refresh_order`, a PnL that cannot be computed) are dropped until logging arrives in step 6, with a comment at each spot. Messages follow upstream; the duplicate-order message drops Rust's type name: `the 'client_order_id' key {id} was already in the 'orders' map`. `tryOrder` and `tryPosition` throw `IllegalStateException` (upstream's lookup errors), `updateOrder` an `OrderException` of kind `NOT_FOUND` (upstream's `OrderError::NotFound`).
- Counts (`ordersOpenCount` and the rest) walk the intersection without collecting it; lists collect and sort.
- Upstream's `replace_position(…, carry_replay_state = false)` is `addPosition`; carrying replay state comes with snapshots in phase 3. `add_position_without_order` is `addPositionWithoutOrder`, and `index_venue_order_id` is `indexVenueOrderId`.
- Test fixtures: the order, position, event and instrument stubs in `puma-model`'s tests move to its `testFixtures` source set (Gradle's `java-test-fixtures`), so `puma-common` and later modules use them without copies.

### Upstream tests to port in 5b (97)

Several tests end with `assert!(cache.check_integrity())`, or check the index, rebuild it with `build_index` and check again. Their Java versions keep the first checks, assert the index against a test helper (`IndexInvariants`) that applies `check_integrity`'s in-memory rules to the cached orders and positions, and leave the rebuild half for phase 6, when `build_index` arrives. As upstream, a position ID in the strategy and position-order indexes may name a position not cached yet while an unfilled order is assigned to it.

Upstream's cache holds clones, so a test's order and the cached one diverge once the test applies an event to its own copy. The Java cache holds the instance it is given, so the Java tests take a `replay` copy where upstream relies on that. Upstream builds closed positions by setting `side = Flat`; the Java tests close them with an opposite fill. Stand-ins: `audusd_sim` is a linear perpetual with its terms, `futures_contract_es` is `cryptoFutureBtcusdt` (PnL in USDT), `commodity_gold` and `equity_aapl` are a USD future and a USD perpetual, and `make_pair` is a USD/EUR perpetual. Upstream's borrowed views and iterators have no Java counterpart, so the API-consistency tests compare IDs, orders, counts and `has…`.

- Orders and their indexes (31): `add_emulated_order_indexes_in_orders_emulated`, `add_non_emulated_order_not_in_orders_emulated`, `add_order_indexes_accepted_snapshot`, `add_order_with_account_id_populates_account_index`, `client_order_ids_filtering`, `client_order_ids_state_buckets_with_filters`, `correct_order_indexing`, `emulated_order_indexes_in_orders_active_local`, `has_orders_with_side_filter`, `initialized_order_indexes_in_orders_active_local`, `order_cancel_rejected_clears_pending_cancel_local`, `order_when_accepted`, `order_when_empty`, `order_when_filled`, `order_when_initialized`, `order_when_rejected`, `order_when_submitted`, `orders_count_with_filters_and_side`, `orders_for_position`, `orders_query_apis_are_consistent`, `released_order_indexes_in_orders_active_local`, `try_order_when_empty`, `try_order_when_initialized`, `unknown_filter_consistent_across_new_apis`, `unknown_filter_returns_empty_across_query_methods`, `update_closed_emulated_order_removes_from_orders_emulated`, `update_order_applies_event_to_cached_order`, `update_order_rejects_invalid_transition_without_mutating`, `update_order_rejects_venue_fallback_when_event_client_id_differs`, `update_order_returns_not_found_for_missing_order`, `update_released_order_removes_from_orders_emulated`.
- Venue order IDs (11): `add_order_rejects_conflicting_snapshot_venue_id_history`, `add_order_replacement_indexes_new_venue_order_id`, `add_order_replacement_rejects_venue_id_conflict_before_commit`, `add_venue_order_id_rejects_cross_order_claim_and_retains_historical_alias`, `index_venue_order_id_establishes_forward_mapping_when_unmapped`, `index_venue_order_id_registers_superseded_generation_without_moving_current_mapping`, `index_venue_order_id_rejects_cross_order_claim`, `replace_order_rejects_reverse_venue_id_conflict_before_commit`, `update_order_allows_venue_id_change_for_order_updated`, `update_order_rejects_cross_order_venue_id_claim_atomically`, `update_order_rejects_fill_with_venue_id_owned_by_another_order_atomically`.
- Replacing orders and positions (12): `add_order_replace_existing_overwrites_value`, `add_order_replacement_clears_closed_lifecycle`, `add_order_replacement_clears_pending_cancel_when_closed`, `add_order_replacement_moves_position_and_client_mappings`, `add_order_replacement_preserves_other_orders_in_old_buckets`, `add_order_replacement_removes_old_filters`, `add_order_replacement_removes_unbacked_position_and_strategy`, `replace_order_cleans_up_orphaned_source_position`, `replace_order_moves_position_indexes`, `replace_order_overwrites_value`, `replace_order_preserves_independently_indexed_position`, `replace_position_moves_netting_account_index`.
- Positions (17): `add_position_resolves_unspecified_oms`, `add_position_with_non_ascii_symbol`, `oms_type_returns_actual_position_oms`, `position_filters_with_state_and_side`, `position_flip_netting_mode_cleans_up_closed_index` (without its snapshot line), `position_ids_filtering`, `position_when_empty`, `position_when_some`, `positions_query_apis_are_consistent`, `try_position_when_empty`, `try_position_when_some`, `update_position_from_fill_applies_to_canonical_state`, `update_position_from_fill_duplicate_leaves_canonical_state_unchanged` (without its database call counter), `update_position_from_fill_refuses_unknown_position`, `update_position_from_fill_rejection_preserves_canonical_state`, `update_position_moves_held_position_to_closed_index`, `update_position_refuses_never_added_position`.
- Exec algorithms and spawns (4): `exec_spawn_totals_exclude_closed_orders_when_active_only`, `orders_for_exec_algorithm_applies_filters`, `orders_for_exec_algorithm_unknown_id_returns_empty`, `orders_for_exec_algorithm_unknown_venue_returns_empty`.
- Unrealized PnL (21): `calculate_unrealized_pnl_bar_selection_by_ts_init`, `calculate_unrealized_pnl_bar_selection_equal_close_tie_break`, `calculate_unrealized_pnl_falls_back_to_bar`, `calculate_unrealized_pnl_falls_back_to_mark_price`, `calculate_unrealized_pnl_falls_back_to_trade`, `calculate_unrealized_pnl_for_flat_position_returns_zero`, `calculate_unrealized_pnl_for_flat_position_without_quotes_returns_zero`, `calculate_unrealized_pnl_non_positive_spot_quotes`, `calculate_unrealized_pnl_rejects_negative_quote_when_instrument_forbids_negative_prices`, `calculate_unrealized_pnl_skips_empty_quote_side_and_falls_back`, `calculate_unrealized_pnl_skips_non_positive_mark_for_currency_pair`, `calculate_unrealized_pnl_skips_non_positive_quote_without_cached_instrument`, `calculate_unrealized_pnl_skips_sentinel_prices`, `calculate_unrealized_pnl_skips_zero_mark_for_inverse_position_without_cached_instrument`, `calculate_unrealized_pnl_source_precedence`, `calculate_unrealized_pnl_uses_exit_side`, `calculate_unrealized_pnl_valid_zero_and_negative_quotes_with_cached_instrument`, `calculate_unrealized_pnl_valid_zero_and_negative_quotes_without_cached_instrument`, `calculate_unrealized_pnl_valid_zero_quote_for_inverse_option_with_cached_instrument`, `calculate_unrealized_pnl_valid_zero_quote_for_inverse_option_without_cached_instrument`, `calculate_unrealized_pnl_zero_futures_quote_requires_size`.
- Market data, missed in 5a because its name mentions a position (1): `add_bar_historical_equal_ts_event_time_bar_replaces_at_position`.

### Out of scope in 5b

Of `tests.rs`'s 507 tests, 74 are ported in 5a and 97 here (20 of them deferred from 5a: 19 unrealized PnL tests, less the legacy one, and the two unknown-filter tests). That leaves 336: the 45 that 5a's list still skips, with their reasons above, and 291 more, which wait for the phase that brings their subject:

| Subject | Tests | Phase |
| --- | --- | --- |
| Database backing, persistence, loading, restore | 112 | 6 |
| Purge | 51 | 5 or 6 |
| Index rebuild and integrity check (`build_index`, `clear_index`, `check_integrity`) | 8 | 6, with loading |
| Contingency position IDs (run on the load paths) | 6 | 6 |
| `replay_contains_fill`, for hedging position links after a fill void | 3 | 3, with the execution engine's position flips |
| Accounts | 25 | 3 |
| Position snapshots and the realized PnL bound | 14 | 3, with the execution engine |
| External order claims and client routing | 9 | 3 |
| Order books and own order books | 24 | 4 |
| Synthetics, exchange rates, Greeks, yield curves, custom data | 25 | 7 or 8 |
| `PositionAdjusted` (not in the Java model yet) | 1 | 3 |
| DeFi midpoint precisions | 1 | none (no DeFi) |
| Rust borrows, owned copies and `_mut` references | 8 | none |

Order lists were added in step 7b: `addOrderList` (a list ID already cached is refused), `orderList`, `tryOrderList`, `orderListExists` and `orderLists(filter)`, sorted by list ID. The filter matches the list's own instrument and strategy, and an account when any of its cached orders has it. Adding a list does not add its orders or check that they are cached, as upstream. `reset` clears the lists. Tests (4 ported, in `CacheOrderListsTest`): `test_add_order_list`, `test_try_order_list_when_empty`, `test_try_order_list_when_added`, `test_add_order_list_when_already_exists_errors`. Added: each filter, the order of results, and `reset`.

5a's skipped list moves accordingly: of its 19 unrealized PnL tests, 18 are ported here and `calculate_unrealized_pnl_legacy_commodity_quote` stays skipped (it removes `allows_negative_price` from a serialized position, which phase 6's serde can express); of its 8 index tests, the two unknown-filter tests are ported here, and the rebuild, integrity and borrowed-view tests stay skipped.

### Properties and benchmark (5b)

- jqwik (`CacheIndexPropertiesTest`): 20 to 80 random adds, replacements, order events and fills over four orders, the fills opening or growing positions as the execution engine would, leave `IndexInvariants` empty after every step, and every filtered query equal to the cached orders that match, sorted. Of 300 runs, about 40% end with a position, 70% with a closed order and 50% with an open one (jqwik's statistics).
- JMH (`CacheOrdersBenchmark`), ten instruments with `open` orders and positions each, querying one of them (`./gradlew :puma-common:jmh -Pjmh.includes=CacheOrdersBenchmark`). Baseline on the development machine (Apple silicon, Java 25, 5 iterations), time and allocation per operation:

| Benchmark | open = 10 | open = 1,000 |
| --- | --- | --- |
| Order lifecycle (add, submitted, accepted, filled; events built in the operation) | 2.0 µs, 3.6 KB | 2.1 µs, 3.8 KB |
| `ordersOpenCount(instrument)` | 114 ns, 56 B | 18 µs, 144 B |
| `ordersOpen(instrument)` | 329 ns, 256 B | 131 µs, 24 KB |
| `positionsOpenCount(instrument)` | 117 ns, 80 B | 19 µs, 144 B |
| `positionsOpen(instrument)` | 315 ns, 256 B | 133 µs, 35 KB |
| `calculateUnrealizedPnl` at the latest quote | 106 ns, 584 B | 123 ns, 584 B |

Lists of 1,000 cost most in sorting by ID, which upstream also does. Counts collect nothing. The PnL allocates its `Decimal` arithmetic, which is why it stays on demand.

### Oracle (5b)

None. The wheel's cache answers queries but has no `add_order`, `add_position` or `update_order`, so it cannot be fed orders. The execution engine's parity scenarios in phase 3 cover the cache's order and position state end to end.
