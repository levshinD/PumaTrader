# 0002. Fixed-point `long` values with 9 decimals

- Status: Proposed
- Date: 2026-12-24

## Context

NautilusTrader stores Price, Quantity and Money as fixed-point integers. Standard precision is `i64` with 9 decimals; high precision is `i128` with 16 decimals, and the Python wheels default to high precision. Java has no 128-bit integer and no value types yet. Parity tests need exact, not approximate, equality.

## Decision

- `Price` and `Money`: a `long` raw value and a `byte` precision, up to 9 decimals (raw = value × 10^9).
- `Quantity`: a `long` raw value checked to stay non-negative on every operation, in place of Nautilus's unsigned type.
- No `double` or `BigDecimal` in engine arithmetic; convert only at the edges.
- If a venue ever needs more than 9 decimals, add a two-`long` `Int128` behind the same API in a new ADR.
- Upstream converts strings, decimals and mantissas to raw values through `i128`. Here those conversions use `long` arithmetic and fall back to `BigInteger` when a step does not fit, with explicit checks at the `i128` limits so overflow errors match upstream. No custom 128-bit type is needed for this.

## Consequences

- Range: about ±9.2 × 10^9 at 9 decimals, which covers Deribit prices, contract sizes and balances. Overflow is checked and throws.
- The oracle wheel (NautilusTrader 2.0.0rc11) runs in high precision: `HIGH_PRECISION = 1`, 16 decimals, 128-bit raw values (checked 2026-12-24). Raw integers therefore never match between the two engines. Parity tests and fixtures compare values as decimal strings at each value's declared precision.
- `Quantity` is unsigned upstream (`u64` in standard precision, maximum 18,446,744,073). A Java `long` gives a maximum of 9,223,372,036, half that range, which is enough for Deribit.
- Derived values (average prices, notional, PnL) are not fixed-point upstream; they use `rust_decimal`. See ADR 0004.
- Open question from the plan: whether 9 decimals is enough for every venue you plan to add.
