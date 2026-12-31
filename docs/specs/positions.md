# Spec: positions and PnL

Phase 1, steps 9 and 10. Module: `puma-model`.
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`.

## Scope

In scope: `Position` built from `OrderFilled` events: open, add, partial close, full close, reopen under the same id, realized and unrealized PnL, commissions, linear and inverse instruments, and the position events `PositionOpened`, `PositionChanged`, `PositionClosed`.

Out of scope for phase 1: position adjustments (`apply_adjustment`, `PositionAdjusted`, base-currency commission adjustments for spot), instrument settlement and close events, the replay journal's price restatements and fill-void corrections, `PositionSnapshot`, and splitting a fill across a reversal (that split belongs to the execution engine in phase 3). Each joins when the engine first needs it. The upstream tests these exclusions skip are listed under "Upstream tests to port".

## Rust sources

| Java | Rust |
| --- | --- |
| `io.pumatrader.model.position.Position` | `crates/model/src/position.rs` (11,951 lines: code to line 3137, then 196 test functions, 191 of them rstest cases) and `position/replay.rs` (546 lines, 10 tests) |
| `io.pumatrader.model.position.PositionMath` | the free arithmetic functions in `position.rs` (`from_raw`, `exact_add`, `proportion`, `mul_rounded`, `add_rounded`, `add_pnl`, `div`, `as_f64`, …) |
| `io.pumatrader.model.events.position.*` | `crates/model/src/events/position/{opened,changed,closed,mod}.rs` |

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

## Port notes and deviations (step 9)

- **Read-only `Position`.** `Position` is a sealed read-only interface. `MutablePosition` is the class behind it, with the constructor, `apply` and `FillOutcome`; the engine and the cache use it. Strategies get `Position`, a live view, where upstream gives them copies ([`kernel.md`](kernel.md#read-only-orders-and-positions)).
- **Identity checks on every fill.** Upstream's panicking `apply` skips the instrument and position-id checks; only `try_apply` makes them. The Java `apply` always checks, so `test_position_filled_with_buy_order_then_sell_order` gives its closing fill the position's id instead of upstream's `T1`.
- **All or nothing.** `apply` computes the new state on a copy and commits it only when every step succeeds, so a refused fill leaves the position unchanged, as upstream's `try_apply` promises. Tests compare a full state snapshot before and after.
- **Price restatements are refused.** Upstream restates the open average when a second fill arrives for the same order and trade at a new price; that needs the replay journal. The Java `apply` throws `UnsupportedOperationException` for it instead of silently mis-accounting. Exact duplicates (same event id, or a trade from an earlier cycle) are ignored, as upstream does.
- **`history` stands in for the replay journal.** The position keeps every applied fill across cycles, used only to recognise duplicates. `events()` still returns the current cycle's fills, as upstream.
- **CurrencyPair stand-ins.** `CurrencyPair` is not ported (no Deribit spot in the first scope). Upstream's `audusd_sim` fixture becomes a linear `CryptoPerpetual` with the same terms (base AUD, quote and settlement USD, price precision 5, size precision 0). The behaviour under test does not depend on the instrument class.
- **Logging omitted.** Upstream's `log::warn!` calls on ignored fills are dropped; the model has no logger. The return value `FillOutcome.IGNORED` carries the same information.
- **`realizedReturn`** is computed through a port of `rust_decimal`'s `as_f64`, so the double matches upstream bit for bit. `PositionMathTest` pins it against values from `rust_decimal` 1.43.0.

## Upstream tests to port

Ported (128 JUnit cases in `PositionTest`, `PositionPnlTest`, `PositionMathTest`, `PositionEventsTest`): about 76 `position.rs` tests covering fills, partial and full closes, reopen and reversal, linear and inverse PnL, the harmonic open average, commissions, unrealized and total PnL, notional value, and the checked arithmetic; plus the event tests in `events/position/{opened,changed,closed,mod}.rs`. Tests that only assign struct fields and read them back are not ported. The four tests that use serde only to compare state before and after a refusal use a state snapshot instead.

Skipped, with the reason:

| Group | Tests | Reason |
| --- | --- | --- |
| Adjustments | 45 | `apply_adjustment` and `PositionAdjusted` are out of scope |
| Settlement and instrument close | 10 | out of scope |
| Fill voids | 24 | the replay journal's void corrections are out of scope |
| Replay, restatement and purge | 20 in `position.rs`, 10 in `position/replay.rs` | need the replay journal |
| `split_commission_qty`, `fold_net_position` | 17 | the execution engine's reversal split (phase 3) |
| Serde restoration | 1 (`test_position_restoration_preserves_basis_and_fractional_pnl`) | needs the event journal |
| High-precision (`defi`) inputs | 8 (`test_new_checked_preserves_sixteen_digit_inputs`, `…_eighteen_digit_foreign_commission`, `test_try_pnl_preserves_eighteen_digit_inputs`, `test_domain_subtraction_rejects_unsupported_input_before_cancellation`, `test_new_checked_preserves_high_precision_fill_values`, `test_try_apply_rejects_unrepresentable_input_without_mutation`, `test_check_accounting_accepts_high_precision_stored_values`, `test_domain_operations_preserve_mixed_raw_scales`) | the model uses standard precision (9 decimals), so these inputs cannot occur |
| `test_bank_closed_cycle_pnl_rejects_overflow` | 1 | exercises void and replay code |

`events/position/adjusted.rs` (2) and `snapshot.rs` (6) belong to the out-of-scope types.

## Oracle fixtures (step 10)

- `oracle/position_sequences.py` runs scripted fill sequences through NautilusTrader 2.0.0rc11's `Position` and writes one TSV row per fill to `puma-model/src/test/resources/oracle/position-sequences.tsv`, with the position's state after the fill: side, entry, `signedQty`, quantity, peak, buy and sell quantities, average prices, the cost and close accumulators, realized PnL, realized return, commissions, the unrealized and total PnL and notional at a reference price, order ids and timestamps. `PositionSequenceOracleTest` replays every case and requires every value to match.
- One TSV in the action syntax of the order-sequence oracle, not JSON per case as first planned: `puma-model`'s tests have no JSON library, and the format matches the existing oracle.
- Instruments are Deribit's: `BTC-PERPETUAL` and `ETH-PERPETUAL` (inverse, coin-settled), `BTC_USDC-PERPETUAL` (linear) and `BTC-27MAR26` (inverse future). Options are left out: upstream's only Deribit option stub does not model Deribit's coin premium.
- Cases: long open and close in profit and in loss; short; scale in; scale out over several partial closes; close and reopen; reversal in one fill; commissions in the settlement currency and in another currency; awkward prices that give non-terminating quotients.
- The wheel runs in high precision (16 decimals, ADR 0002), the model in standard precision (9). Average prices, costs and quantities are exact `Decimal` values and compare exactly. Realized PnL is compared as the rounded `Money` plus its remainder, an exact sum the same in both precisions. Unrealized PnL, total PnL and notional exist only rounded, so the test rounds the wheel's 16 decimals half to even to 9; the script refuses a value that is a tie at 9 decimals, where that double rounding could differ.
- The fixtures are generated files: commit them, and regenerate them only when the oracle version changes.

## Properties (jqwik)

`PositionPropertiesTest`, on `BTC_USDC-PERPETUAL` and `BTC-PERPETUAL`:

- Opening and fully closing at the same price with no commission, in one or two closing fills, gives zero realized PnL (linear and inverse).
- For linear instruments, the realized PnL of a round trip equals `(exit − entry) × qty × multiplier`, signed by side, rounded half to even at the currency's precision. The reference is computed with `BigDecimal`.
- After every fill of a random sequence: `quantity == |signedQty|`, `side` agrees with the sign of `signedQty`, the position is closed exactly when flat, `peakQty >= quantity`, and `signedQty == buyQty − sellQty`.
