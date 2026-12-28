# Orders, risk, execution and portfolio

**Status.** The order and position models are built: [`orders.md`](../specs/orders.md), [`positions.md`](../specs/positions.md). The engines below are planned for phase 3 and have no spec yet, so this describes upstream's design and how it should map to Java.

## Who does what

| Component | Responsible for | Never does |
| --- | --- | --- |
| `Strategy` | Deciding what to trade; creating orders | Changing an order's state itself |
| `RiskEngine` | Checking submits and modifies before they leave | Talking to a venue |
| `ExecutionEngine` | Routing commands; applying order events; opening, changing and closing positions | Inventing venue results |
| `ExecutionClient` | Translating commands and results for one venue | Touching the cache |
| `Portfolio` | Balances, margin, exposure and PnL | Deciding whether an order is allowed |

## Command and event flow

Commands go down and events come back up.

```mermaid
flowchart LR
    strategy[Strategy]
    risk[RiskEngine]
    exec[ExecutionEngine]
    client[ExecutionClient]
    cache[(Cache)]
    portfolio[Portfolio]
    strategy -->|submit, modify| risk
    strategy -->|cancel, query| exec
    risk -->|approved| exec
    exec -->|command| client
    client -->|order event| exec
    exec -->|update| cache
    exec -->|order and position events| portfolio
    exec -->|order and position events| strategy
```

**Cancels skip the risk engine.** A cancel can only reduce exposure, so nothing should be able to block it.

## Orders are built from events

An order starts with `OrderInitialized`, and every later change is an event applied to it. Each event is checked against the transition table, applied, and then added to the order's history. An event the table does not allow is refused and changes nothing.

```mermaid
stateDiagram-v2
    [*] --> INITIALIZED
    INITIALIZED --> DENIED: risk check fails
    INITIALIZED --> SUBMITTED
    SUBMITTED --> REJECTED
    SUBMITTED --> ACCEPTED
    SUBMITTED --> FILLED
    ACCEPTED --> TRIGGERED: stop-limit only
    ACCEPTED --> PARTIALLY_FILLED
    ACCEPTED --> FILLED
    ACCEPTED --> CANCELED
    ACCEPTED --> EXPIRED
    TRIGGERED --> FILLED
    PARTIALLY_FILLED --> FILLED
    PARTIALLY_FILLED --> CANCELED
    CANCELED --> FILLED: late fill
    FILLED --> VOIDED: fill voided
```

This is the main path. `OrderStatusTransitions` holds the full table, including `PENDING_UPDATE`, `PENDING_CANCEL` and fills that arrive after an order has closed.

## Risk checks

A failed submit produces `OrderDenied`; a failed modify produces `OrderModifyDenied`. Neither reaches the venue.

- Price and quantity precision; positive prices where the instrument requires them
- Minimum and maximum quantity and notional, plus a configurable limit per order
- A GTD order has not already expired
- A reduce-only order does not increase the position
- Enough balance, for cash accounts
- Submit and modify rate limits
- The trading state:

| State | Allows |
| --- | --- |
| `ACTIVE` | Everything |
| `REDUCING` | Reduce-only submits, cancels and queries |
| `HALTED` | Cancels and queries only |

`HALTED` is the natural kill switch: it stops new risk while still letting open orders be cancelled.

## Denied, rejected or unknown

The most important rule in live execution is to separate what we know from what we don't.

| Evidence | Meaning | Result |
| --- | --- | --- |
| It failed before being sent | The venue never saw it | `OrderDenied`, `OrderModifyDenied` or `OrderCancelDenied` |
| The venue answered | Its answer is final | `OrderAccepted`, `OrderRejected`, `OrderFilled` and so on |
| Timeout, disconnect, unreadable reply | **The venue may have acted** | The order stays in flight until the venue's data settles it |

- **A timeout is not a rejection.** Treating it as one can leave a live order nobody is tracking.
- **Never blindly resend an order command.** A repeated submit can place a second order. Reads are safe to retry.

## Fills

- **Duplicates.** The same trade ID at the same price is refused. At a new price it restates that trade's price and adds no quantity.
- **Overfills.** Refused by default. When allowed, the extra quantity is tracked and the order's remaining quantity stops at zero.
- **Late fills.** A cancelled or expired order can still be filled, because the fill may already have happened at the venue.
- **Voids.** The venue can take back a fill. The order recalculates from the fills that remain.

## Positions

The order management type decides how fills map to positions:

| Type | Positions per instrument and strategy |
| --- | --- |
| `NETTING` | One. Buys and sells offset each other |
| `HEDGING` | Several can be open at once |

Deribit nets positions, so `NETTING` is the normal case. If a fill is larger than the open position on the other side, the execution engine splits it: one part closes the position, the rest opens a new one.

## Portfolio

Holds what is derived from orders, positions and prices: balances, margin, net exposure, realized and unrealized PnL.

- **Unrealized PnL is calculated on request,** not on every quote. It uses `Decimal`, which is too slow for the market data path.
- **It must match upstream** to the last digit, since the parity test compares final PnL.
- **Deribit options margin is a gap.** Upstream models margin as a percentage of notional and does not implement Deribit's margin modes. It needs its own spec, written from Deribit's documentation.

## Sources

- NautilusTrader: [Execution](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/execution/index.md), [Execution policies](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/execution/policies.md), [Portfolio](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/portfolio.md)
