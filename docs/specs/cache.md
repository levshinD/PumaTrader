# Spec: cache

Phase 2, step 5a (instruments and market data). Step 5b (orders, positions and their indexes) extends this spec. Module: `puma-common`, package `io.pumatrader.common.cache`.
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
| `index.rs`, `filter.rs`, `position.rs` | 980 | step 5b |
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
