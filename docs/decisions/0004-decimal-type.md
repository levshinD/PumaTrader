# 0004. A `Decimal` type that matches `rust_decimal`

- Status: Proposed
- Date: 2026-12-24

## Context

NautilusTrader stores prices, quantities and money in fixed-point integers (ADR 0002), but its derived values are computed in `rust_decimal::Decimal` (version 1.43.0 at the pinned commit). That covers order average price and slippage (`orders/mod.rs`, `FillTotals`), notional value (`instruments/mod.rs`, `try_notional_value`), position average prices, signed quantity and PnL (`position.rs`), and instrument margin rates. `Decimal` is a 96-bit integer mantissa with a scale from 0 to 28, and division rounds to what fits, so an average price can be `1.6666666666666666666666666667`. Those values reach fills, positions and reports, so exact parity needs the same arithmetic in Java.

CLAUDE.md bans `double` and `BigDecimal` in engine arithmetic, for speed and determinism.

## Options

1. **A `Decimal` value type in `puma-core` that reproduces `rust_decimal`**: 96-bit mantissa held in a `long` and an `int` (or two `long`s), scale 0–28, with the same rounding on multiply, divide and rescale. Immutable record. Allocates one small object per result, but these calculations run per fill, not per market data tick.
2. **`BigDecimal` with a `MathContext` set to imitate `rust_decimal`**: quicker to write, but `rust_decimal` limits by mantissa bits and by scale, not by significant digits, so a `MathContext` gives different answers near the limits. Slower, and against CLAUDE.md.
3. **Fixed-point only**, rounding derived values straight to 9 decimals: simplest and fastest, but average prices and inverse PnL would differ from NautilusTrader in their last digits, and the parity test would fail.

## Decision

Option 1. `io.pumatrader.core.Decimal` implements add, subtract, multiply, divide, rescale with banker's rounding, compare, and parse and format, with `rust_decimal` 1.43.0's results. It is the only non-fixed-point number type allowed in engine arithmetic. Conversions to and from `Price`, `Quantity` and `Money` follow upstream's `as_decimal` and `from_decimal` rules.

## Performance

`Decimal` is slower than `long` arithmetic, so the decision rests on where it runs and how it is built.

- **Not `BigDecimal`.** `BigDecimal` is slow because it is arbitrary-precision, keeps its digits in a `BigInteger`, and allocates on almost every operation. This type has a fixed 96-bit mantissa and a scale of 0–28, like `rust_decimal`.
- **A `long` fast path.** When both operands' mantissas and the result fit in 64 bits, which covers almost all prices, quantities and PnL, operations use plain `long` arithmetic. Only overflow and division fall back to 128-bit arithmetic with `Math.multiplyHigh`. No `BigInteger` and no arrays in main code.
- **Off the market data path.** Upstream uses `Decimal` for average fill price, notional value and position PnL, which run once per fill. Book deltas, quotes, trades and matching stay in fixed-point `long`s. Fills are far rarer than ticks, live and in backtests.
- **Unrealized PnL is lazy.** The one place `Decimal` could reach a hot path is marking open positions on every quote. The portfolio (phase 3) computes unrealized PnL when asked, not on every price update, as NautilusTrader does.
- **Upstream made the same trade.** NautilusTrader is a Rust engine built for speed, and it still uses `rust_decimal` for these values.
- **Parity outweighs the cost.** Fixed-point only (option 3) would be faster, but average prices and inverse PnL would differ from NautilusTrader in their last digits, sometimes changing the rounded `Money`. The parity test is the main check on the port, so it stays exact.

### Benchmark acceptance check

Step 2 adds JMH benchmarks in `puma-core/src/jmh` (applying the `puma.jmh-conventions` plugin to `puma-core`) before any other module depends on `Decimal`:

- `add`, `multiply` and `divide` on typical values (prices with 1–8 decimals, quantities with 0–8), on the fast path and on the 128-bit path.
- The arithmetic of a full fill update, written out with `Decimal` alone: the order average-price fold, plus linear and inverse realized PnL for one fill, as `orders/mod.rs` and `position.rs` compute them. Once `Order` and `Position` exist (steps 8 and 9), a `puma-model` benchmark repeats it on the real classes.
- The same operations on `long` fixed-point as a baseline, and on `BigDecimal` as a reference point (in the benchmark source set only).
- Run with `-prof gc` to report allocation per operation.

Accept this ADR only when:

- the full fill update averages under 1 µs;
- fast-path `add` and `multiply` allocate nothing beyond the result object, or nothing at all once escape analysis removes it;
- every operation is faster than its `BigDecimal` equivalent.

If a limit is missed, record the numbers here and choose again before step 3 starts. The numbers become the baseline that later JMH runs compare against.

## How it is checked

- Port the `rust_decimal` behaviours the model relies on as unit tests, starting from the upstream values in `orders/mod.rs` and `position.rs` tests.
- A jqwik property compares every operation with a slow reference model written with `BigDecimal` in test code (BigDecimal stays out of main code).
- Read `rust_decimal`'s division and multiplication rounding in its 1.43.0 source before implementing, and record the rule here. Do not assume it.

## Consequences

- When accepted, update the value-type rules in CLAUDE.md to name `Decimal` as allowed for derived values.
- `Position.realizedReturn` stays a `double`, as upstream; it is a reporting ratio and never feeds arithmetic.
- `Decimal` is not used on market data hot paths (book deltas, quotes); those stay in fixed-point flyweights.
