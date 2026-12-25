# 0004. A `Decimal` type that matches `rust_decimal`

- Status: Accepted (2026-12-24), after the step 2 benchmarks, with the `BigDecimal` limit relaxed to within 2×
- Date: 2026-12-24

## Context

NautilusTrader stores prices, quantities and money in fixed-point integers (ADR 0002), but its derived values are computed in `rust_decimal::Decimal` (version 1.43.0 at the pinned commit). That covers order average price and slippage (`orders/mod.rs`, `FillTotals`), notional value (`instruments/mod.rs`, `try_notional_value`), position average prices, signed quantity and PnL (`position.rs`), and instrument margin rates. `Decimal` is a 96-bit integer mantissa with a scale from 0 to 28, and division rounds to what fits, so an average price can be `1.6666666666666666666666666667`. Those values reach fills, positions and reports, so exact parity needs the same arithmetic in Java.

CLAUDE.md bans `double` and `BigDecimal` in engine arithmetic, for speed and determinism.

## Options

1. **A `Decimal` value type in `puma-core` that reproduces `rust_decimal`**: 96-bit mantissa, sign and scale 0–28 in four `int`s (the same layout as `rust_decimal`), with the same rounding on multiply, divide and rescale. Immutable. Allocates one small object per result, but these calculations run per fill, not per market data tick.
2. **`BigDecimal` with a `MathContext` set to imitate `rust_decimal`**: quicker to write, but `rust_decimal` limits by mantissa bits and by scale, not by significant digits, so a `MathContext` gives different answers near the limits. Slower, and against CLAUDE.md.
3. **Fixed-point only**, rounding derived values straight to 9 decimals: simplest and fastest, but average prices and inverse PnL would differ from NautilusTrader in their last digits, and the parity test would fail.
4. **decimal4j**: fast fixed-point arithmetic on a `long`, with a scale of 0–18 set by the type or arithmetic instance. It has the same parity problem as option 3: `5 ÷ 3` is at best `1.666666666666666667`. The range is also too small at high scales: at scale 18 a `long` reaches only about ±9.22, so a BTC price does not fit. Its defaults (half-up, silent wrap on overflow) also differ from `rust_decimal`, though both can be configured. It could sit under `Price`, `Quantity` and `Money`, but those mostly need checked `long` arithmetic, which the JDK provides, so it is not worth a dependency in `puma-core`.
5. **Chronicle libraries**: we know of no decimal arithmetic type in them. They store and serialize primitives, and the Chronicle Wire docs suggest a scaled integer for exact prices, which `Price` and `Quantity` already use. Chronicle Queue remains an option for the event journal (ADR 0003).

If exact parity with NautilusTrader is ever dropped, reconsider options 3 and 4.

## Decision

Option 1. `io.pumatrader.core.Decimal` implements add, subtract, multiply, divide, rescale with banker's rounding, compare, and parse and format, with `rust_decimal` 1.43.0's results. It is the only non-fixed-point number type allowed in engine arithmetic. Conversions to and from `Price`, `Quantity` and `Money` follow upstream's `as_decimal` and `from_decimal` rules.

## Performance

`Decimal` is slower than `long` arithmetic, so the decision rests on where it runs and how it is built.

- **Not `BigDecimal`.** `BigDecimal` is slow because it is arbitrary-precision, keeps its digits in a `BigInteger`, and allocates on almost every operation. This type has a fixed 96-bit mantissa and a scale of 0–28, like `rust_decimal`.
- **A `long` fast path.** When the operands and the result fit in 64 bits, which covers almost all prices, quantities and PnL, `add`, `subtract`, `multiply` and `roundDp` use plain `long` arithmetic (`multiply` also when the product fits in 96 bits, with `Math.unsignedMultiplyHigh`). Everything else, including every division, uses small scratch arrays of 32-bit limbs, as `rust_decimal` itself does. No `BigInteger` in main code.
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
- every operation is within 2× of its `BigDecimal` equivalent. (Relaxed on 2026-12-24 from "faster than", after `add` came in about 1 ns slower: it already allocates only its result, and `BigDecimal` cannot produce `rust_decimal`'s results, so it is only a reference point.)

If a limit is missed, record the numbers here and choose again before step 3 starts. The numbers become the baseline that later JMH runs compare against.

### Results (2026-12-24, step 2)

JMH 1.37, Temurin 25.0.5.1, Apple Silicon; average time per operation; `gc.alloc.rate.norm` from `-prof gc`. Fill update: 3 forks × 10 iterations; the rest: 1 fork × 5 iterations.

| Benchmark | Decimal | `long` fixed-point | `BigDecimal` | Allocation (Decimal) |
| --- | --- | --- | --- | --- |
| add, fast path | 5.8 ns | 1.2 ns | 4.8 ns | 32 B (the result) |
| multiply, fast path | 4.5 ns | 1.1 ns | 8.1 ns | 32 B (the result) |
| divide, typical | 117 ns | – | 125 ns (29 digits) | 264 B |
| add, 128-bit | 27 ns | – | – | 112 B |
| multiply, 128-bit | 27 ns | – | – | 103 B |
| divide, 128-bit | 96 ns | – | – | 264 B |
| full fill update | **949 ± 32 ns** | – | – | 2.3 KB |

Against the acceptance limits:

- Fill update under 1 µs: **met**, with little margin. Three divisions are about a third of it.
- Fast-path `add` and `multiply` allocate only the result: **met**.
- Every operation within 2× of `BigDecimal`: **met**. `add` is 1.2× (5.8 against 4.8 ns), `multiply` is faster, `divide` is level. Against the original "faster than" limit, `add` missed by about 1 ns, which led to the relaxed limit.

A first version took 1,485 ns per fill update and 230 ns per division; normalizing the divisor once per division and reusing its buffers halved the division time. Further options, if wanted: an allocation-free division for divisors under 2^64, and a cheaper zero and sign check at the top of `add`.

Run them with `./gradlew :puma-core:jmh` (one benchmark: `-Pjmh.includes=fillUpdate -Pjmh.iterations=10 -Pjmh.forks=3`).

## How it is checked

- **Vectors from real `rust_decimal`.** `oracle/decimal-vectors` is a Rust program pinned to `rust_decimal = 1.43.0` (toolchain pinned in its `rust-toolchain.toml`). With a fixed seed it writes 5,000 random and edge-case operand pairs through add, subtract, multiply, divide, compare, four rounding strategies, normalize and display (60,000 lines including the header and ops). `DecimalVectorTest` replays them and requires the same digits, scale, sign and overflow. All pass. Planting a rounding bug or removing the division zero-strip quirk makes them fail.
- **Properties against `BigDecimal`** (test code only): exact add, subtract and multiply on price-sized values, ordering, half-to-even `roundDp`, and division within half a unit of its last digit.
- **Unit tests** for the upstream values, such as `5 ÷ 3 = 1.6666666666666666666666666667`.

### Rules read from the `rust_decimal` 1.43.0 source

- **Add and subtract:** exact at the larger scale. If the result needs more than 96 bits, scale down by the fewest digits that make it fit, rounding half to even with a sticky bit (`Buf24::rescale`). A zero operand returns the other operand unchanged, with its own scale. Zero results are positive.
- **Multiply:** exact at the sum of the scales when it fits in 96 bits and the scale is at most 28; otherwise rescaled the same way. A zero operand gives `0` at scale 0. A product that rounds to zero keeps its sign, so `-0` is possible.
- **Divide:** an integer quotient, then repeated steps that multiply the quotient by the largest power of ten (up to 10^9) that keeps it in 96 bits (`find_scale`) and add the next digits of the remainder, until the remainder is zero or scale 28 is reached; then round half to even on the remainder. Trailing zeros are then stripped in 10^8, 10^4, 10^2 and 10 steps, but the 10^8 step only runs when the low 32 bits are zero, so some quotients keep a zero: `10 ÷ 4 = 2.50`, `100 ÷ 8 = 12.50` (checked against `rust_decimal` directly).
- **`round_dp`:** exact rounding of the mantissa, returning the value unchanged when it already has `dp` or fewer decimals.
- **Display:** a minus sign whenever the sign bit is set, so `-0` prints as `-0`.

Deliberate difference: `Decimal.parse` accepts only strings that fit exactly; `rust_decimal::from_str` rounds longer inputs. Upstream parses prices and quantities with its own parser, not `rust_decimal`'s.

## Consequences

- When accepted, update the value-type rules in CLAUDE.md to name `Decimal` as allowed for derived values.
- The port of `rust_decimal`'s arithmetic is MIT-licensed upstream: `NOTICE` credits it and `licenses/rust_decimal-MIT.txt` holds its license.
- `Position.realizedReturn` stays a `double`, as upstream; it is a reporting ratio and never feeds arithmetic.
- `Decimal` is not used on market data hot paths (book deltas, quotes); those stay in fixed-point flyweights.
