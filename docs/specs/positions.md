# Spec: positions and PnL

Phase 1, steps 9 and 10. Module: `puma-model`.
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`.

## Scope

In scope: `Position` built from `OrderFilled` events: open, add, partial close, full close, reopen under the same id, realized and unrealized PnL, commissions, linear and inverse instruments, and the position events `PositionOpened`, `PositionChanged`, `PositionClosed`.

Out of scope for phase 1: position adjustments (`apply_adjustment`, `PositionAdjusted`, base-currency commission adjustments for spot), instrument settlement and close events, the replay journal's price restatements and fill-void corrections, `PositionSnapshot`, and splitting a fill across a reversal (that split belongs to the execution engine in phase 3). Each joins when the engine first needs it. Before step 9 starts, list which upstream tests these exclusions skip, so nothing in scope is dropped by accident.

## Rust sources

| Java | Rust |
| --- | --- |
| `io.pumatrader.model.position.Position` | `crates/model/src/position.rs` (about 12,000 lines, mostly tests; 199 tests) |
| `io.pumatrader.model.events.position.*` | `crates/model/src/events/position/{opened,changed,closed}.rs` |

## Behaviour

Upstream module docs (`position.rs`, lines 1–40) are the contract for the arithmetic:

- Positions keep `signedQty`, `avgPxOpen`, `avgPxClose` and realized PnL in `Decimal` (ADR 0004), not in fixed-point types. `quantity` and `peakQty` are `Quantity`; realized PnL is reported as `Money` in the settlement currency.
- Converting a fixed-point input to `Decimal` rejects precision loss and overflow.
- Products, cost sums, divisions and proportional intermediates round at `Decimal` precision (`mul_rounded`, `add_rounded`, `div`). A non-zero operand or result that would vanish at that precision is an error, except that a PnL sum may absorb a residual smaller than one settlement-currency unit (`add_pnl`).
- Every derived `Money` value rounds half to even at its currency's precision.

Fill handling (`apply` → `apply_fill`):

- The fill must be for the position's instrument and carry the position's id.
- A buy adds to a long or reduces a short; a sell does the opposite. Adding updates `avgPxOpen` as the quantity-weighted average. Reducing realizes PnL on the closed quantity and updates `avgPxClose`.
- Linear PnL: `((exitPx × qty) − cost) × multiplier`, where `cost = avgPxOpen × qty`, negated for shorts (`pnl_from_cost`; the multiplier step is skipped when it is exactly 1).
- Inverse PnL (Deribit BTC and ETH perpetuals and futures): `qty × (priorQty ÷ basisCost − 1 ÷ exitPx) × multiplier`, negated for shorts, in the base currency. Prices must be positive. This is where the 28-digit `Decimal` division matters most for parity.
- Commissions add up per currency in an insertion-ordered map. Realized PnL subtracts commissions paid in the settlement currency.
- When quantity reaches zero the side becomes `FLAT`, the position is closed, and `tsClosed` and `durationNs` are set. A later fill with the same position id reopens it, as upstream does, and reopening from flat resets realized PnL.
- `peakQty` is the largest quantity the position reached.
- `realizedReturn` is a `double` upstream (`realized_return: f64`). Keep it a `double`, because it is a reporting ratio, not money. It is the one `double` the model is allowed to hold, and it never feeds back into arithmetic.
- `unrealizedPnl(last)` and `totalPnl(last)` value the open quantity at a given price, with the same linear and inverse rules.

Events:

- `PositionOpened`, `PositionChanged` and `PositionClosed` carry the upstream fields: ids (trader, strategy, instrument, position, account, opening order and, on close, closing order), entry side, side, `signedQty`, quantity, peak quantity, last quantity and price, currency, average open and close prices, realized return and PnL, unrealized PnL, duration, `eventId`, `tsOpened`, `tsClosed`, `tsEvent`, `tsInit`.
- Emitting these events is the portfolio's and execution engine's job (phase 3); `Position` only builds them from its state, as upstream's `PositionOpened::create` and similar do.

## Upstream tests to port

- `position.rs`: every test for fills, partial and full closes, reopen, linear and inverse PnL, commissions, unrealized and total PnL, and the `Decimal` precision-loss errors. Skip adjustment, settlement, replay-restatement and fill-void tests for now, and list them in the PR with the reason.
- `events/position/{opened,changed,closed}.rs`: construction from a position.

## Oracle fixtures (step 10)

- `oracle/position_fixtures.py` builds positions in NautilusTrader 2.0.0rc11 from scripted fill sequences and writes each to `puma-model/src/test/resources/fixtures/positions/<case>.json`: the inputs, then after each fill the side, `signedQty`, quantity, peak quantity, average prices, realized PnL, realized return, commissions, and unrealized PnL at a reference price.
- Cases: long open and close in profit and in loss; short; scale in; scale out over several partial closes; close and reopen; linear (BTC-USDC-PERPETUAL style) and inverse (BTC-PERPETUAL style); commissions in the settlement currency and in another currency; awkward prices that give non-terminating quotients.
- A JUnit test replays every fixture into the Java `Position` and requires every value to match. Compare decimal strings, not raw integers, because the wheel runs in high precision (ADR 0002).
- The fixtures are generated files: commit them, and regenerate them only when the oracle version changes.

## Properties (jqwik)

- Opening and fully closing at the same price with no commission gives zero realized PnL.
- For linear instruments, the realized PnL of a round trip equals `(exit − entry) × qty × multiplier`, signed by side, to the currency's precision.
- `quantity == |signedQty|`, and `side` agrees with the sign of `signedQty`.
