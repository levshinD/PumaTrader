# Spec: market data types

Phase 2, step 2. Module: `puma-model`, package `io.pumatrader.model.data`.
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`.

The kernel (`kernel.md`) carries these types on the bus, stores them in the cache and hands them to actors and strategies. Phase 1 did not port them.

## Scope

In scope: `QuoteTick`, `TradeTick`, `Bar` with `BarType` and `BarSpecification`, `MarkPriceUpdate`, `IndexPriceUpdate`, `FundingRateUpdate`, a sealed `Data` interface over them, and the enums `PriceType`, `AggressorSide`, `BarAggregation`, `AggregationSource`.

Out of scope:

- Order book types (`OrderBookDelta`, `OrderBookDeltas`, `OrderBookDepth10`, `BookOrder`), with the order book in phase 4. `Data` stays sealed and gains them then.
- `InstrumentStatus` and `InstrumentClose`, with the Deribit live adapter (phase 5) and instrument settlement.
- `OptionGreeks`, option chains and Black–Scholes, in phase 7.
- `CustomData`, `DataType`, batches (`batch.rs`), betting and DeFi data.
- Time-bar bounds (`get_time_bar_start`, `get_time_bar_bounds`, calendar origins and time zones), with bar aggregation in `puma-data` (phase 8).
- `Bar.to_trade_ticks` and `BarTickSizes`, with bar-driven execution in the backtest engine (phase 4).
- Arrow metadata (`get_metadata`, `get_fields`), with the Parquet catalog reader (phase 4). Serde, JSON and msgpack round trips, with the event journal (phase 6).

## Rust sources

| Java | Rust |
| --- | --- |
| `QuoteTick` | `crates/model/src/data/quote.rs` (693 lines, 22 tests) |
| `TradeTick` | `crates/model/src/data/trade.rs` (563 lines, 21 tests) |
| `Bar`, `BarType`, `BarSpecification` | `crates/model/src/data/bar.rs` (3,057 lines, 56 tests) |
| `MarkPriceUpdate` | `crates/model/src/data/mark.rs` (246 lines, 8 tests) |
| `IndexPriceUpdate` | `crates/model/src/data/index.rs` (233 lines, 7 tests) |
| `FundingRateUpdate` | `crates/model/src/data/funding.rs` (355 lines, 8 tests) |
| `Data` | `crates/model/src/data/mod.rs` (`Data`, `HasTsInit`) |
| enums | `crates/model/src/enums.rs` (`PriceType`, `AggressorSide`, `BarAggregation`, `AggregationSource`) |

## Behaviour

All types are immutable records with `instrumentId` (except `Bar`, which has a `BarType`), `tsEvent` and `tsInit`. `Data` is a sealed interface with `tsInit()` (upstream `HasTsInit`) and `instrumentId()`.

- **`QuoteTick`**: bid and ask price and size. The two prices must share a precision, and so must the two sizes (`new_checked`: "'bid_price.precision' u8 of … was not equal to 'ask_price.precision' u8 of …"). Bid above ask is allowed, as upstream. `hasSameBidAsk`. `extractPrice(PriceType)` and `extractSize(PriceType)` for BID, ASK and MID; any other type throws "Cannot extract price from quote with price type {type}". The mid is the raw midpoint (`i64::midpoint`, which rounds towards zero) at precision + 1, capped at 9. Display: `{instrument},{bid},{ask},{bidSize},{askSize},{tsEvent}`.
- **`TradeTick`**: price, size, `AggressorSide`, `TradeId`. Size must be positive ("invalid `Quantity` for 'size' not positive, was {size}"). Display: `{instrument},{price},{size},{aggressor},{tradeId},{tsEvent}`.
- **`MarkPriceUpdate`** and **`IndexPriceUpdate`**: one `Price` value. Display: `{instrument},{value},{tsEvent},{tsInit}`.
- **`FundingRateUpdate`**: `rate` as `Decimal`, nullable `interval` (minutes) and `nextFundingNs`. Equality and hash use only instrument, rate, interval and next funding time, not the timestamps, as upstream. Display prints the optional fields as Rust's `Option` debug form (`Some(480)`, `None`), as upstream.
- **`BarSpecification`**: step (positive), `BarAggregation`, `PriceType`. Time steps must be periodic: a millisecond step divides 1000, a second or minute step divides 60, an hour step divides 24, a month step divides 12, and the step may not equal the next unit (1000 ms, 60 s, 60 min, 24 h), except 12 months, which upstream allows. The interval must be representable (`try_time_interval`). `timedelta` (month = 30 days and year = 365 days, as proxies), `isTimeAggregated`, `isThresholdAggregated`, `isInformationAggregated`. Display: `{step}-{AGGREGATION}-{PRICE_TYPE}`.
- **`BarType`**: standard (`instrumentId`, spec, `AggregationSource`) or composite (also a composite step, aggregation and source), a sealed interface with two records. Parsing and display follow upstream exactly: `BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL`, and composite `…-INTERNAL@1-MINUTE-EXTERNAL`. Parse errors keep upstream's token positions and messages. `standard()`, `composite()`, `idSpecKey()` (ignores the aggregation source), `isExternallyAggregated`, `isInternallyAggregated`.
- **`Bar`**: OHLC prices, volume. Checks, in upstream's order: high ≥ open, high ≥ low, high ≥ close, low ≤ close, low ≤ open, each failing with upstream's message. Display: `{barType},{open},{high},{low},{close},{volume},{tsEvent}`.
- `get_bar_interval` and `get_bar_interval_ns` are ported, as `BarType.interval()` and `intervalNs()`: the kernel's time-bar subscriptions need them, and they have no time-zone logic.

### Port notes

- **Unsigned values.** Upstream's `usize` step and `u64` interval nanoseconds are held in a Java `long` and treated as unsigned (`Long.compareUnsigned`, `toUnsignedString`). Steps above `Long.MAX_VALUE` are valid for non-time bars, as upstream, and the longest valid intervals (30,500 weeks, 213,503 days, 584 years) exceed `Long.MAX_VALUE` nanoseconds. Timestamps are not: they follow `UnixNanos`, non-negative signed `long`s up to 2262 (decided 2026-12-27), so the oracle's largest timestamp is `i64::MAX`, not `u64::MAX`.
- **Validation always runs.** Upstream has an unchecked `BarSpecification::new` and `BarType::new_composite`; Java records always validate. The three upstream tests that bypass validation to reach the guards in `timedelta` and `get_bar_interval` (`get_bar_interval_step_exceeds_i64`, the week-overflow test, `timedelta_year_overflow`) become tests that the constructor refuses the step. `try_time_interval` and `try_duration_days` stay package-private, so their guards are still tested directly.
- **Panics.** `timedelta` on a non-time aggregation and `interval` on a non-time bar type throw `IllegalStateException` with upstream's panic message ("Timedelta not supported for aggregation type: TickImbalance", "Aggregation not time based"). Upstream's Python binding words the second differently ("…, was Tick"); the Java port follows the Rust core.
- **Parsing.** The step token parses as Rust's `usize::from_str`: an optional `+` and ASCII digits only. Java's `parseUnsignedLong` alone also accepts non-ASCII digits.
- `QuoteTick.extractPriceAsDouble` is upstream's `extract_price_f64`, for the Python boundary.

### Hot paths

These are records. CLAUDE.md asks for flyweights on hot paths (quotes, book deltas). The flyweights belong to the inbound Disruptor slots (phase 5, `puma-live`) and the Parquet reader (phase 4): a component receives a view, and copies it into a record only if it keeps it. The kernel's JMH baseline (kernel step 4) measures publishing a `QuoteTick` record, so that cost is known before then.

## Upstream tests to port

Ported: every test that pins construction, validation, extraction, equality, display, parsing and the bar interval. Skipped, with the reason:

| File | Skipped | Reason |
| --- | --- | --- |
| `quote.rs` | `get_metadata`, `get_fields` | Arrow schema (phase 4) |
| `trade.rs` | `get_metadata`, `get_fields`, `trade_tick_serialization`, `deserialize_raw_string` | Arrow and serde (phases 4 and 6) |
| `mark.rs`, `index.rs`, `funding.rs` | `*_json_serialization`, `*_msgpack_serialization`, `*_serde_json` (9 in all) | serde (phase 6) |
| `bar.rs` | `bar_to_trade_ticks*` (5), `time_bar_bounds_preserve_local_calendar_origin`, `get_time_bar_start*` (4) | bar execution (phase 4), bar aggregation (phase 8) |
| `bar.rs` | `json_serialization`, `msgpack_serialization`, `bar_deserialization_rejects_invalid_ohlc`, `bar_specification_deserialization_rejects_invalid_step` | serde (phase 6) |
| `mod.rs` | all 5 (depth macro forms, batch views) | book depth and batches are out of scope |

Builder tests (`quote_tick_builder`, `trade_tick_builder`, `bar_specification_builder_rejects_invalid_step`) become tests of the records' constructors. Tests that panic in Rust (`*_panics`) and their `new_checked` twins become one test each of the thrown exception and message. Hash and clone tests become equality and hash-code checks. Upstream's `test_bar_equality` builds struct literals with low above open, which the constructor refuses; the Java test uses valid bars.

## Oracle

`oracle/data_strings.py` writes 804 rows: every aggregation with 39 steps (including 0, the periodicity edges, the interval limits and `u64::MAX`), 56 `BarType` strings (valid, composite, malformed, and Deribit option names with dashes), and quotes, trades, bars, mark, index and funding updates with their display strings, mid prices and error messages. `DataStringsTest` builds the same values and compares.

Where the wheel (2.0.0rc11) is behind the pinned commit, `data-strings-pinned.tsv` holds the pinned result in place of the oracle row, naming the upstream test behind it, as `order-sequences-pinned.tsv` does. The test fails when a pinned row matches the oracle, so the row can be dropped after an upgrade. One row today: the wheel has no `PriceType::Index`, which the pinned `enums.rs` defines as 6.

## Properties (jqwik)

- `BarType` display then parse returns the same `BarType`, for standard and composite types. Ported from upstream's `prop_bar_type_string_round_trip`, with its generators, plus Deribit symbols. Upstream's other bar properties cover `to_trade_ticks` and time-bar bounds, which are out of scope.
- `BarSpecification` accepts a time step exactly when the periodicity rule above allows it.
- `QuoteTick` mid lies between bid and ask (inclusive), for any bid and ask at the same precision.
