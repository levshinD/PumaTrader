# Spec: order events and orders

Phase 1, steps 7 and 8. Module: `puma-model`.
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`.

## Scope

In scope: the order events, the order status state machine, and four order types: `MarketOrder`, `LimitOrder`, `StopMarketOrder`, `StopLimitOrder`.

Out of scope: `MarketToLimit`, `MarketIfTouched`, `LimitIfTouched`, trailing stops, order lists and contingent orders (OTO, OCO, OUO), emulation, execution algorithms, batch events (`*_batch.rs`), the order builder, and order snapshots. The state machine still keeps the Emulated and Released states and their rules, because the table is ported whole and costs nothing to keep. Contingency, emulation and exec-algorithm fields are kept on `OrderInitialized` as nullable fields, so events keep the upstream shape.

## Rust sources

| Java | Rust |
| --- | --- |
| `io.pumatrader.model.events.order.*` | `crates/model/src/events/order/*.rs` |
| `io.pumatrader.model.events.order.OrderDeniedReason` | `crates/model/src/events/order/denied_reason.rs` |
| `io.pumatrader.model.orders.OrderStatusTransitions` | `crates/model/src/orders/mod.rs` (`OrderStatus::transition`, lines 225–320) |
| `io.pumatrader.model.orders.OrderCore` and `Order` | `crates/model/src/orders/mod.rs` (`Order` trait, `OrderCore`) |
| `io.pumatrader.model.orders.{MarketOrder,LimitOrder,StopMarketOrder,StopLimitOrder}` | `crates/model/src/orders/{market,limit,stop_market,stop_limit}.rs` |

## Events

- A sealed `OrderEvent` interface, one record per event: `OrderInitialized`, `OrderDenied`, `OrderEmulated`, `OrderReleased`, `OrderSubmitted`, `OrderAccepted`, `OrderRejected`, `OrderCanceled`, `OrderExpired`, `OrderTriggered`, `OrderPendingUpdate`, `OrderPendingCancel`, `OrderModifyRejected`, `OrderCancelRejected`, `OrderUpdated`, `OrderFilled`, `OrderFillVoided`. Also port `OrderCancelDenied` and `OrderModifyDenied`, which are not in the transition table (they are rejections before the order reaches the venue).
- Every event carries `traderId`, `strategyId`, `instrumentId`, `clientOrderId`, `eventId` (`UUID4`), `tsEvent`, `tsInit`, `reconciliation`, and nullable `causationId`. Venue-side events add `venueOrderId` and `accountId` where upstream has them.
- `OrderFilled` carries `tradeId`, `orderSide`, `orderType`, `lastQty`, `lastPx`, `currency`, `liquiditySide`, nullable `positionId` and `commission`, and nullable `info`.
- `OrderInitialized` carries the full order definition (side, type, quantity, time in force, post-only, reduce-only, quote quantity, price, trigger price and type, expire time, display quantity, and the out-of-scope fields as nullable).
- Events are immutable records. Validate in compact constructors as the upstream `new_checked` methods do.
- `info` and the exec-algorithm params are insertion-ordered maps (`LinkedHashMap` wrapped unmodifiable), matching upstream `IndexMap` (CLAUDE.md determinism rules).

## State machine

- `OrderStatus` has: Initialized, Denied, Emulated, Released, Submitted, Accepted, Rejected, Canceled, Expired, Triggered, PendingUpdate, PendingCancel, PartiallyFilled, Filled, Voided.
- Port the whole upstream `transition` table, about 90 rules, as data: a two-level `EnumMap` from current status and event kind to the next status. Any pair not in the table throws `InvalidOrderStateTransition`, as upstream returns `InvalidStateTransition`.
- A `Filled` event in the table means "filled or partially filled": after a fill, the status is `Filled` if leaves quantity is zero, and `PartiallyFilled` otherwise (`update_fill_status`).
- `PendingUpdate` and `PendingCancel` remember the previous status. A `ModifyRejected`, `CancelRejected` or `Updated` event in a pending state restores it, as the upstream handlers do.
- Only the types in `TRIGGERABLE_ORDER_TYPES` can reach `Triggered`. Of the four MVP types that is `StopLimit` only; a `StopMarket` executes on trigger with no Triggered state.
- Applying an event goes in this order, as `OrderCore::apply`: check the transition, run the handler for the event, then append the event to the order's history. A rejected transition leaves the order unchanged.

## Order state

- `OrderCore` holds the state shared by all order types: ids, side, type, quantity, time in force, flags, status and previous status, the event list, venue order ids seen, trade ids, filled quantity, leaves quantity, overfill quantity, average price, slippage, commissions, liquidity side, position id, and the timestamps (`tsInit`, `tsSubmitted`, `tsAccepted`, `tsLast`).
- Each order type is a final class that holds an `OrderCore` and adds its own fields (limit price, trigger price, trigger type, expire time, display quantity). Orders are mutable, owned by the engine thread, and never shared across threads (CLAUDE.md).
- Validation on creation, from each type's `new_checked`: positive quantity, display quantity not above quantity, time in force consistent with expire time (GTD needs an expire time), and the price and trigger checks of each type.

## Fill handling

From `OrderCore::filled`:

- `filledQty += lastQty`. If that passes the order quantity, record the overfill quantity, and for fill-report orders raise the quantity.
- `leavesQty -= lastQty`, but never below zero.
- Set the venue order id unless the fill names an earlier one; set position id when the fill has one; append the trade id; set liquidity side and `tsLast`; set `tsAccepted` on the first fill if unset.
- Commissions add up per currency in an insertion-ordered map.
- Average price is a fold of `Σ(qty × px) / Σqty` in `Decimal` (ADR 0004), kept as a running total across fills. This reproduces upstream quotients such as `1.6666666666666666666666666667`.
- A repeated fill with the same `tradeId` and the same latest price is a duplicate and is rejected. The same trade id with a new price restates that trade's contribution to the average, and leaves quantity and status unchanged.
- `OrderFillVoided` rebuilds the fill-derived state from the fills that remain, rather than subtracting from running totals.
- Slippage derives from the average price against a reference price, by side, as `set_slippage` does.

## Upstream tests to port

- `orders/mod.rs` (162 tests): the transition table, fills, average price, voids, duplicates, pending-state restores, slippage.
- `orders/{market,limit,stop_market,stop_limit}.rs` (about 12 each): construction and validation.
- `events/order/*.rs`: construction, validation and string forms.

Add one generated test per row of the transition table, plus one per status checking that every event outside the table is rejected.

## Properties (jqwik)

- Random event sequences through the state machine never reach a status the table does not allow, and a rejected event never changes the order.
- `filledQty + leavesQty == quantity` while there is no overfill.
- Average price lies between the lowest and highest fill price.

## Deliberate differences from NautilusTrader

- Four order types only; the rest join as strategies need them.
- No `OrderAny` enum dispatch: a sealed `Order` interface over the four final classes does the same.
