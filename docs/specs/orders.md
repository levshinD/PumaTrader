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
| `io.pumatrader.model.orders.OrderStatusTransitions` | `crates/model/src/orders/mod.rs` (`OrderStatus::transition`, lines 225–320) |
| `io.pumatrader.model.orders.OrderCore` and `Order` | `crates/model/src/orders/mod.rs` (`Order` trait, `OrderCore`) |
| `io.pumatrader.model.orders.{MarketOrder,LimitOrder,StopMarketOrder,StopLimitOrder}` | `crates/model/src/orders/{market,limit,stop_market,stop_limit}.rs` |

## Events

Step 7. Package `io.pumatrader.model.events.order`.

- A sealed `OrderEvent` interface with only the fields every event has: `traderId`, `strategyId`, `instrumentId`, `clientOrderId`, `eventId` (`UUID4`), `tsEvent`, `tsInit`, `reconciliation`, nullable `causationId`, plus `kind()` (an `OrderEventType`), `typeName()` and `toDebugString()`.
- One record per event: `OrderInitialized`, `OrderDenied`, `OrderEmulated`, `OrderReleased`, `OrderSubmitted`, `OrderAccepted`, `OrderRejected`, `OrderCanceled`, `OrderExpired`, `OrderTriggered`, `OrderPendingUpdate`, `OrderPendingCancel`, `OrderModifyDenied`, `OrderModifyRejected`, `OrderCancelDenied`, `OrderCancelRejected`, `OrderUpdated`, `OrderFilled`, `OrderFillVoided`. Each has upstream's fields in upstream's order, and `recordsHaveUpstreamFieldsInUpstreamOrder` pins them.
- Event-specific fields are kept as upstream has them: `releasedPrice`, `duePostOnly`, `protectionPrice`, `isQuoteQuantity`, `correctionId`, `isReopened`, `commissionVoided`, `info`, and on `OrderInitialized` the trailing, contingency, exec-algorithm and `tags` fields. Events without a `reconciliation` field (denials, emulation, release, submission) return false, as upstream.
- Optional fields are nullable record components, and `expireTime` is a nullable `Long`. Events are internal engine messages, and a record cannot hide a nullable field behind an `Optional` accessor without renaming it.
- `OrderInitialized` validates as upstream's `new_checked`: "`linked_order_ids` is required for contingent orders" and "`exec_spawn_id` is required when `exec_algorithm_id` is set" (`IllegalArgumentException`).
- `linkedOrderIds` and `tags` are unmodifiable list copies; `info` and `execAlgorithmParams` are unmodifiable `LinkedHashMap` copies, matching upstream `IndexMap` (CLAUDE.md determinism rules). Null stays null, and an empty list stays empty, because upstream prints the two differently.
- `toString()` is upstream's `Display` and `toDebugString()` its `Debug`. Both are checked against the oracle for every event (`oracle/order_event_strings.py`, `OrderEventStringsTest`).
- `OrderEventType` lists upstream's 20 kinds. `PARTIALLY_FILLED` is never an event's kind: a fill is `FILLED`, and the order decides whether it is partly filled.
- `OrderDeniedReason` (49 typed denial reasons) moves to phase 3 with the risk engine, its only user. `OrderDenied` stores its reason as text, as upstream.
- `OrderFilled.splitForPositionFlip` moves to phase 3 with the execution engine, as the positions spec already places the split there. It needs the position arithmetic from step 9.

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
- `events/order/*.rs`: construction, validation and string forms. The serialization tests wait for the event journal (phase 6); `denied_reason.rs`, the batch events and `snapshot.rs` are out of scope.

Add one generated test per row of the transition table, plus one per status checking that every event outside the table is rejected.

## Properties (jqwik)

- Random event sequences through the state machine never reach a status the table does not allow, and a rejected event never changes the order.
- `filledQty + leavesQty == quantity` while there is no overfill.
- Average price lies between the lowest and highest fill price.

## Deliberate differences from NautilusTrader

- Four order types only; the rest join as strategies need them.
- No `OrderAny` enum dispatch: a sealed `Order` interface over the four final classes does the same.
- `OrderEvent` has only the common fields. Upstream's trait has about 50 accessors that return `None` for events without the field; Java callers switch on the sealed type instead.
- No `OrderEventAny`: the sealed `OrderEvent` interface does the same.
- `EventStrings.debugStr` escapes quotes, backslashes and control characters as Rust's `str` `Debug` does, but not the other characters Rust deems unprintable. It is only used for `exec_algorithm_params` in strings.
