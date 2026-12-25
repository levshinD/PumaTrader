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

## Consequences

- Range: about ±9.2 × 10^9 at 9 decimals, which covers Deribit prices, contract sizes and balances. Overflow is checked and throws.
- The NautilusTrader oracle must run in standard precision, or its results must be converted, so that both engines round the same way. Check this when the oracle is set up (open item for the parity harness).
- Open question from the plan: whether 9 decimals is enough for every venue you plan to add.
