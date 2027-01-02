# Order Workflow: States, Events, and Rules

**Status: order model and state machine are built (`puma-model`, phase 1 steps 7–8).** The engines that drive orders in live and backtest runs (`RiskEngine`, `ExecutionEngine`, `ExecutionClient`, `OrderEmulator`) are planned for phase 3; see [`execution.md`](execution.md).

This document is a complete reference for how an order moves from initialization to a terminal state, covering:
- all 15 `OrderStatus` values and their classification flags,
- all 19 `OrderEvent` records and 20 `OrderEventType` kinds,
- state diagrams for the main lifecycle, pending command flows, and fill/void paths,
- all 90 explicit transition rules plus the wildcard and special-case overrides,
- every validation, pending-command, update, fill, void, slippage, and error rule enforced by `OrderCore` and the four built order types.

Upstream source: NautilusTrader `develop` @ `3bc9d273`. Authoritative behavior spec: [`docs/specs/orders.md`](../specs/orders.md).

---

## 1. End-to-End Execution Flow (Planned, Phase 3)

Orders are **event-sourced, mutable state machines** owned exclusively by the single engine thread. Every lifecycle change enters through `MutableOrder.apply(OrderEvent)`, which only the engine calls. Strategies see the read-only `Order`, a live view of the same object.

```mermaid
flowchart LR
    strategy["Strategy"]
    risk["RiskEngine"]
    exec["ExecutionEngine"]
    client["ExecutionClient / Venue"]
    cache[("Cache")]
    portfolio["Portfolio"]

    strategy -->|"submit, modify"| risk
    strategy -->|"cancel, query"| exec
    risk -->|"approved"| exec
    risk -.->|"OrderDenied / OrderModifyDenied"| exec
    exec -->|"command"| client
    client -->|"OrderEvent"| exec
    exec -->|"order.apply(event)"| cache
    exec -->|"order & position events"| portfolio
    exec -->|"order & position events"| strategy
```

- **Cancels skip the risk engine** so nothing can block reducing exposure.
- **Pre-send failures** produce `OrderDenied`, `OrderModifyDenied`, or `OrderCancelDenied` — the venue never saw the command.
- **Venue answers** (`OrderAccepted`, `OrderRejected`, `OrderCanceled`, `OrderExpired`, `OrderFilled`, `OrderFillVoided`, `OrderUpdated`, `OrderModifyRejected`, `OrderCancelRejected`) are authoritative.
- **Timeouts / disconnects** are not rejections. The order stays in flight until venue data or reconciliation settles it. Never blindly resend an order command.

---

## 2. Built vs Out-of-Scope Order Types

| Type | Built? | Notes |
| --- | --- | --- |
| `MARKET` | Yes (`MarketOrder`) | Optional `protectionPrice` set via `OrderUpdated`. Rejects `GTD`. `isPostOnly()` is always `false`. |
| `LIMIT` | Yes (`LimitOrder`) | Requires `price`. Supports `postOnly`, `displayQty`, `expireTime`, `emulationTrigger`, `triggerInstrumentId`. |
| `STOP_MARKET` | Yes (`StopMarketOrder`) | Requires `triggerPrice` and `triggerType`. Executes on trigger; **cannot** reach `TRIGGERED`. Optional `protectionPrice` via `OrderUpdated`. |
| `STOP_LIMIT` | Yes (`StopLimitOrder`) | Requires `price`, `triggerPrice`, and `triggerType`. **Only built type that can reach `TRIGGERED`.** |
| `MARKET_TO_LIMIT`, `MARKET_IF_TOUCHED`, `LIMIT_IF_TOUCHED`, `TRAILING_STOP_MARKET`, `TRAILING_STOP_LIMIT` | No | `MutableOrder.fromInit` throws `IllegalArgumentException("Order type ... is not supported yet")`. |

Order type sets defined on `Order`:
- `STOP_ORDER_TYPES`: `STOP_MARKET`, `STOP_LIMIT`, `MARKET_IF_TOUCHED`, `LIMIT_IF_TOUCHED`
- `LIMIT_ORDER_TYPES`: `LIMIT`, `STOP_LIMIT`, `LIMIT_IF_TOUCHED`, `TRAILING_STOP_LIMIT`
- `TRIGGERABLE_ORDER_TYPES`: `STOP_LIMIT`, `TRAILING_STOP_LIMIT`, `LIMIT_IF_TOUCHED`

---

## 3. All 15 Order States (`OrderStatus`)

Defined in `io.pumatrader.model.enums.OrderStatus`.

| # | Status | Category | `isOpen` | `isClosed` | `isInflight` | `isCancellable` | Local Active | Meaning |
| ---: | --- | --- | :---: | :---: | :---: | :---: | :---: | --- |
| 1 | `INITIALIZED` | Local | No | No | No | No | Yes | Instantiated locally from `OrderInitialized`. |
| 2 | `DENIED` | Terminal | No | **Yes** | No | No | No | Rejected locally (invalid, unprocessable, or risk limit) before leaving the system. |
| 3 | `EMULATED` | Local | No | No | No | No | Yes | Held locally in `OrderEmulator` awaiting trigger. |
| 4 | `RELEASED` | Local | No | No | No | No | Yes | Released from `OrderEmulator` or execution algorithm, ready to submit. |
| 5 | `SUBMITTED` | In flight | No | No | **Yes** | No | No | Sent to the venue; awaiting acknowledgement. |
| 6 | `ACCEPTED` | Open | **Yes** | No | No | **Yes** | No | Acknowledged by the venue; working. |
| 7 | `REJECTED` | Terminal | No | **Yes** | No | No | No | Rejected by the venue. |
| 8 | `CANCELED` | Terminal* | No | **Yes** | No | No | No | Canceled at the venue. Still accepts late `FILLED`, `FILL_VOIDED`, and `UPDATED`. |
| 9 | `EXPIRED` | Terminal* | No | **Yes** | No | No | No | Reached GTD expiration. Still accepts late `FILLED`, `FILL_VOIDED`, and `UPDATED`. |
| 10 | `TRIGGERED` | Open | **Yes** | No | No | **Yes** | No | Stop trigger hit on the venue (`TRIGGERABLE_ORDER_TYPES` only). |
| 11 | `PENDING_UPDATE` | Open / In flight | **Yes** | No | **Yes** | **Yes** | No | Modify request sent; waiting for venue answer. |
| 12 | `PENDING_CANCEL` | Open / In flight | **Yes** | No | **Yes** | No | No | Cancel request sent; waiting for venue answer. |
| 13 | `PARTIALLY_FILLED` | Open | **Yes** | No | No | **Yes** | No | At least one fill applied, working quantity remains. |
| 14 | `FILLED` | Terminal* | No | **Yes** | No | No | No | Filled to full quantity. Still accepts `FILL_VOIDED` and `UPDATED` (plus special overrides). |
| 15 | `VOIDED` | Terminal | No | **Yes** | No | No | No | Closed after an authoritative fill void or correction. Only accepts further `FILL_VOIDED`. |

\* "`isClosed()`" is `true`, but the state machine still permits specific late/post-close events (e.g., late fills after `CANCELED`/`EXPIRED`, or voids after `FILLED`).

**Emulation override on `Order`:**
- `Order.isOpen()` returns `emulationTrigger() == null && status().isOpen()`.
- `Order.isInflight()` returns `emulationTrigger() == null && status().isInflight()`.
- `Order.isEmulated()` returns `status() == EMULATED`.
- `Order.isActiveLocal()` returns `LOCAL_ACTIVE_ORDER_STATUSES.contains(status())` (`INITIALIZED`, `EMULATED`, `RELEASED`).

---

## 4. All 20 Event Kinds (`OrderEventType`) and 19 Events

Defined in `io.pumatrader.model.events.order`. `OrderEvent` is a sealed interface implemented by 19 immutable records.

> **Important:** `OrderEventType.PARTIALLY_FILLED` exists to match upstream's enum, but **no event ever returns it**. `OrderFilled.kind()` is always `FILLED`; `OrderCore.updateFillStatus` decides whether the resulting order status is `PARTIALLY_FILLED`, `FILLED`, `VOIDED`, or stays `CANCELED`/`EXPIRED`.

Every `OrderEvent` carries: `traderId`, `strategyId`, `instrumentId`, `clientOrderId`, `eventId` (`UUID4`), `tsEvent`, `tsInit`, `reconciliation` (defaults to `false`), nullable `venueOrderId` (defaults to `null`), and nullable `causationId`.

| Event Record | `OrderEventType` | Has `reconciliation` field | Has `venueOrderId` field | Primary Purpose |
| --- | --- | :---: | :---: | --- |
| `OrderInitialized` | `INITIALIZED` | Yes | No | First event of every order; carries full definition. |
| `OrderDenied` | `DENIED` | No (`false`) | No | Pre-send denial of order submission (reason as text). |
| `OrderEmulated` | `EMULATED` | No (`false`) | No | Placed under local emulation. |
| `OrderReleased` | `RELEASED` | No (`false`) | No | Released from local emulation (clears `emulationTrigger`). |
| `OrderSubmitted` | `SUBMITTED` | No (`false`) | No | Sent to venue; sets `accountId` and `tsSubmitted`. |
| `OrderAccepted` | `ACCEPTED` | Yes | Yes (non-null) | Venue accepted; sets `accountId`, `venueOrderId`, `tsAccepted`. |
| `OrderRejected` | `REJECTED` | Yes | No | Venue rejected; sets `tsClosed`. |
| `OrderCanceled` | `CANCELED` | Yes | Nullable | Order canceled; sets `tsClosed`. |
| `OrderExpired` | `EXPIRED` | Yes | Nullable | Order expired (GTD); sets `tsClosed`. |
| `OrderTriggered` | `TRIGGERED` | Yes | Nullable | Stop price triggered (`TRIGGERABLE_ORDER_TYPES` only). |
| `OrderPendingUpdate` | `PENDING_UPDATE` | Yes | Nullable | Modify request recorded in flight. |
| `OrderPendingCancel` | `PENDING_CANCEL` | Yes | Nullable | Cancel request recorded in flight. |
| `OrderModifyDenied` | `MODIFY_DENIED` | No (`false`) | Nullable | Pre-send denial of modify (wildcard in transition table). |
| `OrderModifyRejected` | `MODIFY_REJECTED` | Yes | Nullable | Venue rejected modify (or `INFLIGHT_TIMEOUT`). |
| `OrderCancelDenied` | `CANCEL_DENIED` | No (`false`) | Nullable | Pre-send denial of cancel (wildcard in transition table). |
| `OrderCancelRejected` | `CANCEL_REJECTED` | Yes | Nullable | Venue rejected cancel. |
| `OrderUpdated` | `UPDATED` | Yes | Nullable | Confirmed change to quantity, price, trigger, protection price, or `isQuoteQuantity`. |
| `OrderFilled` | `FILLED` | Yes | Yes (non-null) | Fill (partial or full), or price restatement for an existing `tradeId`. |
| `OrderFillVoided` | `FILL_VOIDED` | Yes | Yes (non-null) | Cumulative void/correction for one `tradeId`. |

> **Note:** `OrderDeniedReason` (49 typed reasons) and `OrderFilled.splitForPositionFlip` are deferred to phase 3 with `RiskEngine` and `ExecutionEngine`.

---

## 5. State Diagrams

### Main Lifecycle

```mermaid
stateDiagram-v2
    [*] --> INITIALIZED: OrderInitialized

    INITIALIZED --> DENIED: DENIED
    INITIALIZED --> EMULATED: EMULATED
    INITIALIZED --> RELEASED: RELEASED
    INITIALIZED --> SUBMITTED: SUBMITTED
    INITIALIZED --> ACCEPTED: ACCEPTED (external)
    INITIALIZED --> REJECTED: REJECTED (external)
    INITIALIZED --> CANCELED: CANCELED (external)
    INITIALIZED --> EXPIRED: EXPIRED (external)
    INITIALIZED --> TRIGGERED: TRIGGERED (external, stop-limit)

    EMULATED --> RELEASED: RELEASED
    EMULATED --> CANCELED: CANCELED
    EMULATED --> EXPIRED: EXPIRED

    RELEASED --> SUBMITTED: SUBMITTED
    RELEASED --> DENIED: DENIED
    RELEASED --> CANCELED: CANCELED

    SUBMITTED --> ACCEPTED: ACCEPTED
    SUBMITTED --> REJECTED: REJECTED
    SUBMITTED --> CANCELED: CANCELED (FOK/IOC)
    SUBMITTED --> PARTIALLY_FILLED: FILLED (leaves > 0)
    SUBMITTED --> FILLED: FILLED (filled >= qty)

    ACCEPTED --> TRIGGERED: TRIGGERED (stop-limit only)
    ACCEPTED --> REJECTED: REJECTED (stop-limit)
    ACCEPTED --> CANCELED: CANCELED
    ACCEPTED --> EXPIRED: EXPIRED
    ACCEPTED --> PARTIALLY_FILLED: FILLED (leaves > 0)
    ACCEPTED --> FILLED: FILLED (filled >= qty)

    TRIGGERED --> REJECTED: REJECTED
    TRIGGERED --> CANCELED: CANCELED
    TRIGGERED --> EXPIRED: EXPIRED
    TRIGGERED --> PARTIALLY_FILLED: FILLED (leaves > 0)
    TRIGGERED --> FILLED: FILLED (filled >= qty)

    PARTIALLY_FILLED --> ACCEPTED: ACCEPTED
    PARTIALLY_FILLED --> CANCELED: CANCELED
    PARTIALLY_FILLED --> EXPIRED: EXPIRED
    PARTIALLY_FILLED --> PARTIALLY_FILLED: FILLED (leaves > 0)
    PARTIALLY_FILLED --> FILLED: FILLED (filled >= qty)

    CANCELED --> FILLED: FILLED (late, filled >= qty)
    EXPIRED --> FILLED: FILLED (late, filled >= qty)

    FILLED --> VOIDED: FILL_VOIDED
    PARTIALLY_FILLED --> VOIDED: FILL_VOIDED (0 working leaves / unknown)
    ACCEPTED --> VOIDED: FILL_VOIDED (unknown trade)
    TRIGGERED --> VOIDED: FILL_VOIDED (unknown trade)

    DENIED --> [*]
    REJECTED --> [*]
    VOIDED --> [*]
```

Self-loops (`UPDATED`, `MODIFY_DENIED`, `CANCEL_DENIED`, same-state `FILL_VOIDED`, and `CANCELED`/`EXPIRED` staying closed on partial late fills) are omitted above for clarity; see the full table in Section 6.

### Pending Command Transitions (`PENDING_UPDATE` & `PENDING_CANCEL`)

```mermaid
stateDiagram-v2
    state "Open / Submitted\n(SUBMITTED, ACCEPTED,\nTRIGGERED, PARTIALLY_FILLED)" as ACTIVE

    ACTIVE --> PENDING_UPDATE: PENDING_UPDATE
    ACTIVE --> PENDING_CANCEL: PENDING_CANCEL

    PENDING_UPDATE --> PENDING_UPDATE: PENDING_UPDATE / SUBMITTED / UPDATED* / MODIFY_REJECTED* / CANCEL_REJECTED / FILL_VOIDED
    PENDING_UPDATE --> PENDING_CANCEL: PENDING_CANCEL
    PENDING_UPDATE --> ACCEPTED: ACCEPTED
    PENDING_UPDATE --> TRIGGERED: TRIGGERED
    PENDING_UPDATE --> REJECTED: REJECTED
    PENDING_UPDATE --> CANCELED: CANCELED
    PENDING_UPDATE --> EXPIRED: EXPIRED
    PENDING_UPDATE --> FILLED: FILLED (filled >= qty, no upsize)
    PENDING_UPDATE --> VOIDED: FILL_VOIDED (0 working leaves)

    PENDING_CANCEL --> PENDING_CANCEL: PENDING_CANCEL / MODIFY_REJECTED / CANCEL_REJECTED* / UPDATED* / FILL_VOIDED
    PENDING_CANCEL --> ACCEPTED: ACCEPTED
    PENDING_CANCEL --> REJECTED: REJECTED
    PENDING_CANCEL --> CANCELED: CANCELED
    PENDING_CANCEL --> EXPIRED: EXPIRED
    PENDING_CANCEL --> FILLED: FILLED (filled >= qty, no upsize)
    PENDING_CANCEL --> VOIDED: FILL_VOIDED (0 working leaves)
```

\* When the last pending command resolves via `MODIFY_REJECTED`, `CANCEL_REJECTED`, `MODIFY_DENIED`, `CANCEL_DENIED`, or `UPDATED`, `OrderCore` restores `pendingPreviousStatus` (or `PARTIALLY_FILLED` if `filledQty > 0`, or the remaining `pendingCommands.getLast().status()` if other commands are still in flight).

---

## 6. Complete Transition Table (`OrderStatusTransitions`)

Defined in `io.pumatrader.model.orders.OrderStatusTransitions` and pinned by `order-status-transitions.csv` (90 explicit rules). Any `(status, event)` pair not listed below and not covered by the wildcard or special overrides throws `OrderException` with kind `INVALID_STATE_TRANSITION`.

### Wildcard Rule (Applies to Every Status, Including Terminal)

| Current Status | Event | Next Status |
| --- | --- | --- |
| *Any status* | `MODIFY_DENIED` | *Same status* (still runs `commandRefused` handler) |
| *Any status* | `CANCEL_DENIED` | *Same status* (still runs `commandRefused` handler) |

### All 90 Explicit Rules by Current Status

A table entry of `FILLED` means *"filled or partially filled"*; `OrderCore.updateFillStatus` chooses the final status. Entries marked *(handler decides)* may restore `previousStatus`, move to `PARTIALLY_FILLED`, or close as `FILLED`/`VOIDED` depending on quantities and pending commands.

#### `INITIALIZED` (10 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `DENIED` | `DENIED` | Sets `tsClosed`. |
| `EMULATED` | `EMULATED` | Local emulation. |
| `RELEASED` | `RELEASED` | Emulated orders; clears `emulationTrigger`. |
| `SUBMITTED` | `SUBMITTED` | Sets `accountId`, `tsSubmitted`. |
| `REJECTED` | `REJECTED` | External orders; sets `tsClosed`. |
| `ACCEPTED` | `ACCEPTED` | External orders; sets `accountId`, `venueOrderId`, `tsAccepted`. |
| `CANCELED` | `CANCELED` | External orders; sets `tsClosed`. |
| `EXPIRED` | `EXPIRED` | External orders; sets `tsClosed`. |
| `TRIGGERED` | `TRIGGERED` | External orders (`TRIGGERABLE_ORDER_TYPES` only). |
| `UPDATED` | `INITIALIZED` | In-place modification before submit. |

#### `DENIED` (0 rules)

Terminal. Only wildcard `MODIFY_DENIED` / `CANCEL_DENIED` are permitted.

#### `EMULATED` (4 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `CANCELED` | `CANCELED` | Emulated order canceled locally. |
| `EXPIRED` | `EXPIRED` | Emulated order expired. |
| `UPDATED` | `EMULATED` | In-place modification while emulated. |
| `RELEASED` | `RELEASED` | Clears `emulationTrigger`. |

#### `RELEASED` (4 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `SUBMITTED` | `SUBMITTED` | Sent after release. |
| `DENIED` | `DENIED` | Denied after release. |
| `CANCELED` | `CANCELED` | Execution algorithm cancel. |
| `UPDATED` | `RELEASED` | In-place modification. |

#### `SUBMITTED` (9 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `PENDING_UPDATE` | `PENDING_UPDATE` | Records pending modify command. |
| `PENDING_CANCEL` | `PENDING_CANCEL` | Records pending cancel command. |
| `MODIFY_REJECTED` | `SUBMITTED` | Refusal before acknowledgement. |
| `CANCEL_REJECTED` | `SUBMITTED` | Cancel can fail before submission is acknowledged. |
| `REJECTED` | `REJECTED` | Sets `tsClosed`. |
| `CANCELED` | `CANCELED` | FOK / IOC cases; sets `tsClosed`. |
| `ACCEPTED` | `ACCEPTED` | Sets `accountId`, `venueOrderId`, `tsAccepted`. |
| `UPDATED` | `SUBMITTED` | In-place update while waiting for ack. |
| `FILLED` | `FILLED` *(handler decides)* | `PARTIALLY_FILLED` if `leavesQty > 0` or pending upsize; `FILLED` if `filledQty >= qty`. |

#### `ACCEPTED` (11 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `REJECTED` | `REJECTED` | Stop-limit order rejection on trigger. |
| `PENDING_UPDATE` | `PENDING_UPDATE` | Records pending modify command. |
| `PENDING_CANCEL` | `PENDING_CANCEL` | Records pending cancel command. |
| `MODIFY_REJECTED` | `ACCEPTED` | Keeps `ACCEPTED`. |
| `CANCEL_REJECTED` | `ACCEPTED` | Acceptance can overtake a cancel rejection. |
| `CANCELED` | `CANCELED` | Sets `tsClosed`. |
| `TRIGGERED` | `TRIGGERED` | `TRIGGERABLE_ORDER_TYPES` only (`StopLimitOrder`). |
| `UPDATED` | `ACCEPTED` | May settle to `FILLED` if `filledQty >= qty` (no pending upsize), or `VOIDED`. |
| `EXPIRED` | `EXPIRED` | Sets `tsClosed`. |
| `FILLED` | `FILLED` *(handler decides)* | `PARTIALLY_FILLED`, `FILLED`, or `VOIDED`. |
| `FILL_VOIDED` | `ACCEPTED` *(handler decides)* | Closes as `VOIDED` for an unrecorded trade or zero working leaves. |

#### `REJECTED` (0 rules)

Terminal. Only wildcard `MODIFY_DENIED` / `CANCEL_DENIED` are permitted.

#### `CANCELED` (3 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `FILLED` | `FILLED` *(handler decides)* | Late fill: `FILLED` if `filledQty >= qty`, `VOIDED` if `filledQty < qty && leavesQty == 0 && voidedQty > 0`, otherwise stays `CANCELED`. |
| `FILL_VOIDED` | `CANCELED` *(handler decides)* | Stays `CANCELED` for recorded trade; closes as `VOIDED` for unrecorded trade (`!isReopened`). |
| `UPDATED` | `CANCELED` | May settle to `FILLED` or `VOIDED` if `terminalReconciliation`. |

#### `EXPIRED` (3 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `FILLED` | `FILLED` *(handler decides)* | Late fill: same rule as `CANCELED`. |
| `FILL_VOIDED` | `EXPIRED` *(handler decides)* | Same rule as `CANCELED`. |
| `UPDATED` | `EXPIRED` | Same rule as `CANCELED`. |

#### `TRIGGERED` (10 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `REJECTED` | `REJECTED` | Sets `tsClosed`. |
| `PENDING_UPDATE` | `PENDING_UPDATE` | Records pending modify command. |
| `PENDING_CANCEL` | `PENDING_CANCEL` | Records pending cancel command. |
| `MODIFY_REJECTED` | `TRIGGERED` | Keeps `TRIGGERED`. |
| `CANCEL_REJECTED` | `TRIGGERED` | Keeps `TRIGGERED`. |
| `CANCELED` | `CANCELED` | Sets `tsClosed`. |
| `EXPIRED` | `EXPIRED` | Sets `tsClosed`. |
| `FILLED` | `FILLED` *(handler decides)* | `PARTIALLY_FILLED`, `FILLED`, or `VOIDED`. |
| `UPDATED` | `TRIGGERED` *(handler decides)* | Moves to `PARTIALLY_FILLED` if `filledQty > 0` and no pending commands; may settle to `FILLED` / `VOIDED`. |
| `FILL_VOIDED` | `TRIGGERED` *(handler decides)* | Keeps `TRIGGERED` unless unrecorded trade or zero working leaves. |

#### `PENDING_UPDATE` (13 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `REJECTED` | `REJECTED` | Sets `tsClosed`, clears pending commands. |
| `ACCEPTED` | `ACCEPTED` | Moves pending upsizes to `pendingQuantityUpsizes`, clears `pendingCommands`. |
| `CANCELED` | `CANCELED` | Sets `tsClosed`, clears pending commands. |
| `EXPIRED` | `EXPIRED` | Sets `tsClosed`, clears pending commands. |
| `TRIGGERED` | `TRIGGERED` | Moves pending upsizes to `pendingQuantityUpsizes`, clears `pendingCommands`. |
| `SUBMITTED` | `PENDING_UPDATE` | Real-world out-of-order possibility. |
| `PENDING_UPDATE` | `PENDING_UPDATE` | Stacks another pending modify request. |
| `PENDING_CANCEL` | `PENDING_CANCEL` | Stacks a pending cancel request. |
| `CANCEL_REJECTED` | `PENDING_UPDATE` | Preserves in-flight modification. |
| `MODIFY_REJECTED` | `PENDING_UPDATE` *(handler decides)* | Restores `pendingPreviousStatus` (or `PARTIALLY_FILLED` / next pending command); `INFLIGHT_TIMEOUT` retains upsizes. |
| `UPDATED` | `PENDING_UPDATE` *(handler decides)* | Resolves matching command(s); restores status if queue empties; may settle to `FILLED` / `VOIDED`. |
| `FILLED` | `FILLED` *(handler decides)* | If not settled (`leaves > 0` or pending upsize), stays `PENDING_UPDATE` and sets `previousStatus = PARTIALLY_FILLED`. |
| `FILL_VOIDED` | `PENDING_UPDATE` *(handler decides)* | Keeps `PENDING_UPDATE` (updating restored previous status to `ACCEPTED`/`TRIGGERED` if `filledQty` drops to 0), or closes as `VOIDED`. |

#### `PENDING_CANCEL` (10 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `REJECTED` | `REJECTED` | Sets `tsClosed`, clears pending commands. |
| `PENDING_CANCEL` | `PENDING_CANCEL` | Stacks another pending cancel request. |
| `MODIFY_REJECTED` | `PENDING_CANCEL` | Preserves in-flight cancellation. |
| `CANCEL_REJECTED` | `PENDING_CANCEL` *(handler decides)* | Restores `pendingPreviousStatus` (or `PARTIALLY_FILLED` / next pending command). |
| `CANCELED` | `CANCELED` | Sets `tsClosed`, clears pending commands. |
| `EXPIRED` | `EXPIRED` | Sets `tsClosed`, clears pending commands. |
| `ACCEPTED` | `ACCEPTED` | Failed cancel recovery; moves pending upsizes, clears `pendingCommands`. |
| `UPDATED` | `PENDING_CANCEL` *(handler decides)* | Resolves matching update; restores status if queue empties; may settle to `FILLED` / `VOIDED`. |
| `FILLED` | `FILLED` *(handler decides)* | If not settled, stays `PENDING_CANCEL` and sets `previousStatus = PARTIALLY_FILLED`. |
| `FILL_VOIDED` | `PENDING_CANCEL` *(handler decides)* | Same rule as `PENDING_UPDATE`. |

#### `PARTIALLY_FILLED` (10 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `PENDING_UPDATE` | `PENDING_UPDATE` | Records pending modify command. |
| `PENDING_CANCEL` | `PENDING_CANCEL` | Records pending cancel command. |
| `MODIFY_REJECTED` | `PARTIALLY_FILLED` | Keeps `PARTIALLY_FILLED`. |
| `CANCEL_REJECTED` | `PARTIALLY_FILLED` | Keeps `PARTIALLY_FILLED`. |
| `CANCELED` | `CANCELED` | Sets `tsClosed`. |
| `EXPIRED` | `EXPIRED` | Sets `tsClosed`. |
| `FILLED` | `FILLED` *(handler decides)* | Stays `PARTIALLY_FILLED` while open with `leaves > 0` (or pending upsize); closes as `FILLED` or `VOIDED`. |
| `ACCEPTED` | `ACCEPTED` | Moves pending upsizes, clears `pendingCommands`. |
| `UPDATED` | `PARTIALLY_FILLED` *(handler decides)* | May close as `FILLED` (if downsized to `<= filledQty`) or `VOIDED`. |
| `FILL_VOIDED` | `PARTIALLY_FILLED` *(handler decides)* | Reverts to `ACCEPTED` if `filledQty` drops to 0 and working leaves remain; closes as `VOIDED` if 0 working leaves or unrecorded trade. |

#### `FILLED` (2 rules)

| Event | Table Target | Notes |
| --- | --- | --- |
| `FILL_VOIDED` | `VOIDED` *(handler decides)* | Can reopen to `ACCEPTED` / `PARTIALLY_FILLED` if the void is marked `isReopened` and working leaves > 0; otherwise closes as `VOIDED`. |
| `UPDATED` | `FILLED` | Reconciliation / post-fill update. |

#### `VOIDED` (1 rule)

| Event | Table Target | Notes |
| --- | --- | --- |
| `FILL_VOIDED` | `VOIDED` | Always remains `VOIDED` with `leavesQty = 0`. |

---

### Special Transition Overrides (`OrderCore.transitionForEvent`)

Three cases bypass the raw transition table before falling back to `OrderStatusTransitions.transition`:

1. **Re-close after late fill (`CANCELED` + `OrderCanceled`):** Allowed and returns `CANCELED` if an `OrderFilled` appears after the last `OrderCanceled` in history.
2. **Legacy zero-leaves update override:** When `status == FILLED`, `filledQty > 0`, and history shows the order was closed by a non-reconciliation `OrderUpdated` with `quantity <= filledQty` (after a prior larger quantity):
   - `OrderPendingUpdate` → `PENDING_UPDATE`
   - Non-reconciliation `OrderUpdated` with `quantity > filledQty` → `PARTIALLY_FILLED`
   - `OrderPendingCancel` → `PENDING_CANCEL`
   - `OrderModifyRejected` / `OrderModifyDenied` / `OrderCancelRejected` / `OrderCancelDenied` / `OrderFilled` → `FILLED`
   - `OrderCanceled` (with `venueOrderId == null` or matching order's `venueOrderId`) → `CANCELED`
   - `OrderExpired` → `EXPIRED`
3. **Fill-report order repeat fill:** When `status == FILLED`, event is `OrderFilled`, and `isFillReportOrder()` is `true` → `FILLED` (the handler grows `quantity` to accommodate the additional fill).

A **fill-report order** is a `MARKET` order with `tsSubmitted == null` whose `OrderInitialized` has `reconciliation == true` and tags containing `"FILL_REPORT"`.

---

## 7. Construction & Initialization Rules

### `OrderInitialized` Validation (`new_checked`)

- If `contingencyType != null`, `linkedOrderIds` must be non-null and non-empty (`"`linked_order_ids` is required for contingent orders"`).
- If `execAlgorithmId != null`, `execSpawnId` must be non-null (`"`exec_spawn_id` is required when `exec_algorithm_id` is set"`).
- `linkedOrderIds` and `tags` are stored as unmodifiable list copies; `execAlgorithmParams` is stored as an unmodifiable insertion-ordered `LinkedHashMap`. `null` stays `null` (distinct from empty list when formatted).

### Common & Per-Type Order Checks (`OrderBase` / `fromInit` / `Builder`)

| Check | Applies To | Rule |
| --- | --- | --- |
| Positive quantity | All 4 types | `quantity > 0`. |
| Display quantity | `Limit`, `StopMarket`, `StopLimit` | If `displayQty != null`, `displayQty <= quantity`. |
| GTD expire time | `Limit`, `StopMarket`, `StopLimit` | If `timeInForce == GTD`, `expireTime != null && expireTime != 0`. |
| GTD forbidden | `Market` | `timeInForce != GTD` (`"GTD not supported for Market orders"`). |
| Required `price` | `Limit`, `StopLimit` | Must be non-null. |
| Required `triggerPrice` & `triggerType` | `StopMarket`, `StopLimit` | Both must be non-null. |
| Field normalization | All 4 types | `OrderBase.normalized` clears fields the order type does not use (e.g., `MarketOrder` clears `postOnly`, `price`, `triggerPrice`, `triggerType`, `expireTime`, `displayQty`, `emulationTrigger`, `triggerInstrumentId`; `StopMarketOrder` forces `postOnly = false` and clears `price`). |

### `MutableOrder.fromEvents(List<OrderEvent>)`

- Throws `IllegalArgumentException` if `events` is empty or the first event is not `OrderInitialized` (or fails `fromInit` checks).
- Builds the order from `events.getFirst()`, then calls `order.apply(e)` on each subsequent event in order.

---

## 8. `OrderCore.apply(OrderEvent)` Execution Order & Rules

Every rule runs in this exact sequence. **If any step throws `OrderException`, the order state and history remain completely unchanged.**

1. **Identity validation (`validateEventIdentity`)**
   - `event.clientOrderId()` must equal the order's `clientOrderId` (else `INVARIANT`).
   - `event.strategyId()` must equal the order's `strategyId` (else `INVARIANT`).
   - If `event` is `OrderFilled` and `isFillReportOrder()` is `true`: `instrumentId`, `orderSide`, `accountId`, and `venueOrderId` must match the order (else `INVALID_ORDER_EVENT`).
2. **Fill-void validation (`validateFillVoid`)** — if `event` is `OrderFillVoided` (detailed in Section 11).
3. **Duplicate / restated fill short-circuit** — if `event` is `OrderFilled`:
   - Look up `fill.tradeId()` in `fillIndex` (note: keyed by `tradeId` in `OrderCore.apply`, whereas the helper `Order.isDuplicateFill` additionally checks `orderSide` and `lastQty`).
   - If an earlier fill exists with the same `lastPx`: throw `DUPLICATE_FILL`.
   - If an earlier fill exists with a different `lastPx`: **restate fill price** — update `tsLast`, append event to history, rebuild `avgPx` and `fillTotals` from effective fills, and **return** without running the state transition or changing quantities/status.
4. **Trigger type check:** If `event` is `OrderTriggered` and `orderType` is not in `TRIGGERABLE_ORDER_TYPES` → throw `INVALID_ORDER_EVENT`. (Of the 4 built types, only `StopLimitOrder` may apply `OrderTriggered`.)
5. **Re-init check:** If `event` is `OrderInitialized` → throw `ALREADY_INITIALIZED`.
6. **Replayed expiry short-circuit:** If `event` is `OrderExpired`, status is `EXPIRED` or `FILLED`, and an `OrderFilled` appears after the last `OrderExpired` in history → append event to history and **return** without overwriting status or `tsClosed`.
7. **Transition check (`transitionForEvent`):** Apply special overrides or `OrderStatusTransitions.transition(status, event.kind())` (throws `INVALID_STATE_TRANSITION` if disallowed).
8. **Fill overflow check (`validateFillTotals`):** If `event` is `OrderFilled`, check `filledQty.checkedAdd(lastQty)` and per-currency `commission.checkedAdd(...)` do not overflow fixed-point bounds (else `INVARIANT`).
9. **Previous-state check:** If `OrderModifyRejected` while `PENDING_UPDATE`, or `OrderCancelRejected` while `PENDING_CANCEL`, and `previousStatus == null` → throw `NO_PREVIOUS_STATE`.
10. **Update field validation (`validateUpdateFields`):** If `event` is `OrderUpdated`:
    - `MARKET`: neither `price` nor `triggerPrice` may be non-null.
    - `STOP_MARKET` (and `MARKET_IF_TOUCHED`, `TRAILING_STOP_MARKET`): `price` must be null (`protectionPrice` is allowed).
    - `LIMIT` (and `MARKET_TO_LIMIT`): `triggerPrice` must be null.
    - `STOP_LIMIT` (and `LIMIT_IF_TOUCHED`, `TRAILING_STOP_LIMIT`): both allowed.
    - Violations throw `INVALID_ORDER_EVENT`.
11. **Save `previousStatus`:** Updated to current `status` unless the event is a refusal (`ModifyDenied`, `ModifyRejected`, `CancelDenied`, `CancelRejected`) or the current status is already `PENDING_UPDATE` or `PENDING_CANCEL` (so chained pending requests preserve the status from before the first).
12. **Commit `status = newStatus`**, record pending command transitions (`recordPendingCommand`), execute the event handler, and run type-specific `afterApply(event)`.
13. **Finalize (`recordEvent`):**
    - If `status.isClosed()`, clear `pendingCommands`, `pendingPreviousStatus`, and `pendingQuantityUpsizes`.
    - If the applied `OrderFilled` shared a `tradeId` with a prior `OrderFillVoided`, invalidate `fillTotals = null` so the next fill rebuilds from history.
    - Set `tsLast = event.tsEvent()`, update `fillIndex` (for `OrderFilled`/`OrderFillVoided`), and append `event` to `events`.

---

## 9. Pending Commands & Upsize Rules

`OrderCore` tracks in-flight commands separately from `status` so overlapping or out-of-order responses settle deterministically:

- **`pendingCommands`:** Ordered list of `PendingCommand(status, causationId, quantity)` for `PENDING_UPDATE` and `PENDING_CANCEL`. Deduplicated by `(status, causationId)` when `causationId != null`, or value equality otherwise.
- **`pendingPreviousStatus`:** The status to restore once `pendingCommands` empties. Set when entering a pending state from a non-pending state.
- **`pendingQuantityUpsizes`:** Upsizes (`quantity > current`) whose modify command timed out (`INFLIGHT_TIMEOUT_REASON`) or was superseded by `ACCEPTED`/`TRIGGERED` or a new non-pending command chain before the venue confirmed them.

### Matching Outcomes to Pending Commands

- **With `causationId`:** Matches the entry in `pendingCommands` (and/or `pendingQuantityUpsizes`) with the same `causationId` and kind. If none matches, the refusal is a no-op on the pending lists.
- **Without `causationId` (`OrderUpdated`):**
  1. If `updateQty == order.quantity`: matches the first `PENDING_UPDATE` whose requested quantity is `null` or equals `updateQty` (does not clear `pendingQuantityUpsizes`).
  2. Exact match in `pendingQuantityUpsizes` clears through that index.
  3. Exact match in `pendingCommands` (`PENDING_UPDATE`) prunes updates through that index and clears `pendingQuantityUpsizes`.
  4. Range match in `pendingQuantityUpsizes` (`upsize <= updateQty`) clears through that index.
  5. Range match on the first `PENDING_UPDATE`: matches if requested qty is `null`, or upsize (`order.qty < req <= updateQty`), or downsize (`req < order.qty` and `updateQty < order.qty`, extended through subsequent clamped downsizes).
- **In-flight timeout:** An `OrderModifyRejected` with `reconciliation == true` and `reason.equals("INFLIGHT_TIMEOUT")` removes the pending update **but moves any upsize into `pendingQuantityUpsizes`** instead of dropping it, because the venue may still apply the larger size.
- **Fill limit:** `pendingFillQuantityLimit()` returns the maximum of `quantity`, every `PENDING_UPDATE`'s requested quantity, and every `pendingQuantityUpsizes` quantity.
- **Status restoration:** When a pending command is removed and `status` is still `PENDING_UPDATE` or `PENDING_CANCEL`:
  - If other commands remain: `status = pendingCommands.getLast().status()`.
  - Else if `previous` is closed: restore `previous`.
  - Else if `filledQty > 0`: restore `PARTIALLY_FILLED`.
  - Else: restore `previous` (falling back to `legacyStatus` or `previousStatus`).
- **On `OrderAccepted` / `OrderTriggered`:** Moves any upsizes from `pendingCommands` to `pendingQuantityUpsizes`, clears `pendingCommands`, and clears `pendingPreviousStatus`.

---

## 10. Update, Fill, and Slippage Rules

### `OrderUpdated`

- `terminalReconciliation = event.reconciliation() && event.causationId() == null`.
- `applyUpdatedQuantity(newQuantity)`:
  - `overfillQty = max(filledQty - quantity, 0)`
  - `unfilledQty = max(quantity - filledQty, 0)`
  - `leavesQty = max(unfilledQty - nonReopenedVoidedQty, 0)`
- Removes any `pendingQuantityUpsizes` with `upsize.quantity <= newQuantity`.
- Restores pending status (or moves `ACCEPTED`/`TRIGGERED` with `filledQty > 0` and no pending commands to `PARTIALLY_FILLED`).
- **Amendment settlement (`settleAfterAmendmentOutcome`):** Skipped if already `FILLED`, or (unless `reconciliation`) if closed or `hasPendingUpsizeCommand()`.
  - If `filledQty > 0 && filledQty >= quantity` → `FILLED`, sets `tsClosed = event.tsEvent()`.
  - Else if `settleVoided && leavesQty == 0 && voidedQty > 0` → `VOIDED`, sets `tsClosed = event.tsEvent()` (where `settleVoided = (hadPendingUpsize || terminalReconciliation) && leavesQtyBefore == 0 && nonReopenedVoidedQty > 0`).
- If the resulting status is not closed, clears `tsClosed = null`.
- Updates `venueOrderId` (and appends to `venueOrderIds`) if non-null and changed.
- Updates `isQuoteQuantity = event.isQuoteQuantity()`.
- **Type-specific `afterApply`:**
  - `MarketOrder`: sets `protectionPrice` if `update.protectionPrice() != null`.
  - `LimitOrder`: sets `price` if `update.price() != null` and removes tag `"RECONCILIATION_PRICE_UNKNOWN"`.
  - `StopMarketOrder`: sets `triggerPrice` if non-null and `protectionPrice` if non-null.
  - `StopLimitOrder`: sets `price` and/or `triggerPrice` if non-null.

### `OrderFilled`

- For fill-report orders, if `newFilledQty > quantity`, raises `quantity = newFilledQty` and sets `leavesQty = lastQty`.
- `overfillQty = max(newFilledQty - quantity, 0)`.
- `leavesQty = max(leavesQty - lastQty, 0)`.
- **Status update (`updateFillStatus`):** Let `settles = sourceStatus.isClosed() || !hasPendingUpsizeCommand()`.
  1. If `newFilledQty >= quantity && settles` → `FILLED`, `tsClosed = event.tsEvent()`.
  2. Else if `newFilledQty < quantity && newLeavesQty == 0 && voidedQty > 0 && settles` → `VOIDED`, `tsClosed = event.tsEvent()`.
  3. Else if `sourceStatus` is `CANCELED` or `EXPIRED` → stays `CANCELED` or `EXPIRED`.
  4. Else → `PARTIALLY_FILLED` (clearing `tsClosed = null` for fill-report orders). If `sourceStatus` was `PENDING_UPDATE` or `PENDING_CANCEL`, sets `previousStatus = PARTIALLY_FILLED` and restores `status = sourceStatus`.
- Sets `venueOrderId` **unless** it differs from the current `venueOrderId` and already appeared earlier in `venueOrderIds` (historical fill guard).
- Sets `positionId` if non-null; appends `tradeId` to `tradeIds`; sets `lastTradeId`, `liquiditySide`, `tsLast`; clears `matchingLiquiditySide`.
- Adds `commission` per currency in insertion-ordered `LinkedHashMap`.
- Sets `tsAccepted = event.tsEvent()` on the first fill if `tsAccepted == null`.
- **`avgPx`:** Running `Decimal` fold `Σ(qty × px) / Σ(qty)` (saturating at `Decimal` bounds).

### Slippage (Computed in `afterApply` on `OrderFilled` and `OrderFillVoided`)

- Reference price by order type:
  - `MarketOrder`: none (no slippage computed).
  - `LimitOrder`: `price` (cleared instead if tag `"RECONCILIATION_PRICE_UNKNOWN"` is present).
  - `StopMarketOrder`: `triggerPrice`.
  - `StopLimitOrder`: `price`.
- Formula (`OrderCore.setSlippage`):
  - `BUY`: `avgPx - refPrice` if `avgPx > refPrice`, else `null`.
  - `SELL`: `refPrice - avgPx` if `avgPx < refPrice`, else `null`.
  - No fills (`avgPx == null`): `null`.

---

## 11. Fill Void Rules (`OrderFillVoided`)

A void carries the **cumulative** quantity (and commission) voided from one `tradeId`; a later void for the same `tradeId` replaces the earlier void rather than adding to it.

### Validation Order (Runs Before State Transition)

1. `voidedQty == 0` → `OVER_VOID`.
2. Compared against the latest previous void for the same `tradeId`:
   - `voidedQty < previous.voidedQty` → `STALE_FILL_VOID`.
   - Same `voidedQty`, same `commissionVoided`, and same `isReopened` → `DUPLICATE_FILL_VOID`.
3. **If no local fill exists for `tradeId` (unrecorded fill void from reconciliation):**
   - Must have `isReopened == false`, matching `traderId`, `instrumentId`, `orderSide`, `orderType`, `accountId`, and `venueOrderId` (current or in `venueOrderIds`); else `INVALID_ORDER_EVENT`.
   - `voidedQty <= order.quantity` and `commissionVoided` must be `null` or zero; else `OVER_VOID`.
4. **If a local fill exists for `tradeId` (checked against the trade's first fill):**
   - Must match `venueOrderId`, `accountId`, `orderSide`, `orderType`, `lastPx`, `currency`, `liquiditySide`, and `positionId`; else `INVALID_ORDER_EVENT`.
   - `voidedQty <= fill.lastQty`; else `OVER_VOID`.
   - Commission validation (`INVALID_FILL_VOID_COMMISSION`):
     - Fill has no commission → `commissionVoided` must be `null` or zero.
     - Fill has commission and `commissionVoided == null` → allowed only if no prior void carried a commission.
     - Fill has commission and `commissionVoided != null` → same currency, same sign, `|voided| <= |fill.commission|`, and `|voided| >= |prior.commissionVoided|`.

### Rebuild & Status After Void

Rather than subtracting from running totals, `recomputeFillState` rebuilds `filledQty`, `voidedQty`, `nonReopenedVoidedQty`, `overfillQty`, `avgPx`, `fillTotals`, `commissions`, `tradeIds`, `lastTradeId`, `positionId`, and `liquiditySide` from each trade's **first fill net of its latest void**, priced at its **latest fill price**.

- A void with `isReopened == false` permanently excludes its quantity from `leavesQty` (even across later `OrderUpdated` events).
- A void with `isReopened == true` returns its quantity to `leavesQty`.
- Let `unfilledQty = max(quantity - filledQty, 0)` and `workingLeaves = max(unfilledQty - nonReopenedVoidedQty, 0)`.

Status resolution (evaluated top to bottom):
1. `sourceStatus == VOIDED` or unrecorded trade with `!isReopened` → `VOIDED`, `leavesQty = 0`.
2. `sourceStatus` is `CANCELED` or `EXPIRED` → keep `sourceStatus`, `leavesQty = unfilledQty`.
3. `workingLeaves == 0` and (`sourceStatus.isClosed()` or `(event.reconciliation() && !event.isReopened())` or `!hasPendingUpsizeCommand()`) → `VOIDED`, `leavesQty = 0`.
4. `sourceStatus` is `PENDING_UPDATE` or `PENDING_CANCEL` → keep `sourceStatus`, `leavesQty = workingLeaves`; if `filledQty == 0` and `previousStatus == PARTIALLY_FILLED`, update `previousStatus` (and `pendingPreviousStatus` if non-null) to `TRIGGERED` if `pendingPreviousStatus == TRIGGERED`, else `ACCEPTED`.
5. `sourceStatus == TRIGGERED` → keep `TRIGGERED`, `leavesQty = workingLeaves`.
6. Otherwise → `ACCEPTED` if `filledQty == 0`, else `PARTIALLY_FILLED`, `leavesQty = workingLeaves`.

Timestamp: if the resulting status is open, clear `tsClosed = null`; if closed and `tsClosed == null`, set `tsClosed = event.tsEvent()`.

### `Order.fillTotalsThrough(long ts)`

Returns `(filledQty, avgPx)` considering only fills with `tsEvent <= ts`, net of all voids applied so far. Used by reconciliation to compare against a venue report's `ts_last`.

---

## 12. Error Kinds (`OrderException.Kind`)

| Kind | Triggered When |
| --- | --- |
| `INVALID_ORDER_EVENT` | `OrderTriggered` on non-triggerable order type; mismatched fill fields on a fill-report order; invalid fields on `OrderUpdated` for order type; mismatched metadata or `isReopened` on `OrderFillVoided`. |
| `INVALID_STATE_TRANSITION` | `(status, event.kind())` is not in `OrderStatusTransitions` and not matched by wildcard/overrides. |
| `ALREADY_INITIALIZED` | A second `OrderInitialized` is applied. |
| `NO_PREVIOUS_STATE` | `OrderModifyRejected` in `PENDING_UPDATE` or `OrderCancelRejected` in `PENDING_CANCEL` with `previousStatus == null`. |
| `DUPLICATE_FILL` | `OrderFilled` has the same `tradeId` and `lastPx` as an earlier fill. |
| `DUPLICATE_FILL_VOID` | `OrderFillVoided` repeats the same `voidedQty`, `commissionVoided`, and `isReopened` for its `tradeId`. |
| `STALE_FILL_VOID` | `OrderFillVoided` has a smaller `voidedQty` than the latest void for its `tradeId`. |
| `OVER_VOID` | `OrderFillVoided` has zero quantity, exceeds the fill quantity, exceeds order quantity (unrecorded), or voids non-zero commission on an unrecorded trade. |
| `INVALID_FILL_VOID_COMMISSION` | `OrderFillVoided` commission currency/sign/magnitude conflicts with the fill or shrinks relative to a prior void. |
| `INVARIANT` | Event `clientOrderId` or `strategyId` mismatch; `filledQty` or cumulative `commission` overflow. |
| `NOT_FOUND` | Raised by the cache when no order matches a `ClientOrderId`. |

---

## 13. Key Invariants & Helper Rules

Pinned by `OrderStateMachinePropertiesTest` (jqwik), `OrderStatusTransitionsTest`, `OrderFillVoidTest`, and `OrderSequenceOracleTest`:

- **Atomicity:** Any refused event throws `OrderException` and leaves the entire order state and event history unchanged.
- **Replay determinism:** `MutableOrder.fromEvents(order.events())` reproduces the exact state (including pending commands and upsizes).
- **Closed orders:** Hold no `pendingCommands` and no `pendingQuantityUpsizes`.
- **Quantities:**
  - Open orders: `leavesQty == max(quantity - filledQty - nonReopenedVoidedQty, 0)`.
  - `VOIDED` orders: `leavesQty == 0`.
  - Always: `overfillQty == max(filledQty - quantity, 0)` and `voidedQty >= nonReopenedVoidedQty`.
- **Average price:** Always lies between the lowest and highest effective fill price.
- **Legacy `tsClosed` caveat:** Upstream keeps `tsClosed` from a zero-leaves update through a later pending command and through an `OrderAccepted` that reopens the order.
- **Equality:** `Order` equality and `hashCode` compare `clientOrderId` only, across all order types.
- **Reduce-only check (`wouldReduceOnly`):** `FLAT` → `false`; `LONG` → `SELL && leavesQty <= positionQty`; `SHORT` → `BUY && leavesQty <= positionQty`.
- **Execution-algo & contingency flags:**
  - `isPrimary()`: `execAlgorithmId != null && clientOrderId.equals(execSpawnId)`
  - `isSpawned()`: `execAlgorithmId != null && execSpawnId != null && !clientOrderId.equals(execSpawnId)`
  - `isContingency()`: `contingencyType != null`
  - `isParentOrder()`: `contingencyType == OTO`
  - `isChildOrder()`: `parentOrderId != null`

---

## Sources

- Design & specs: [`execution.md`](execution.md), [`docs/specs/orders.md`](../specs/orders.md)
- Implementation (`puma-model`): `OrderStatus.java`, `OrderEventType.java`, `OrderEvent.java`, `OrderInitialized.java`, `Order.java`, `MutableOrder.java`, `OrderBase.java`, `OrderCore.java`, `OrderStatusTransitions.java`, `OrderException.java`, `MarketOrder.java`, `LimitOrder.java`, `StopMarketOrder.java`, `StopLimitOrder.java`
- Tests & oracle: `order-status-transitions.csv`, `OrderStatusTransitionsTest.java`, `OrderSequenceOracleTest.java`, `OrderStateMachinePropertiesTest.java`, `OrderFillVoidTest.java`
