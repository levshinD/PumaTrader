# Backtest and parity

**Status: planned, phase 4.** No spec yet. This describes upstream's loop at the pinned commit, which the Java engine must reproduce.

A backtest replays recorded data through the same engines used live. Only the edges change:

| | Backtest | Live |
| --- | --- | --- |
| Data | Parquet catalog, read in time order | Venue WebSocket |
| Venue | `SimulatedExchange` | Deribit |
| Clock | `TestClock` | `LiveClock` |
| Way into the engine | Direct calls | Inbound queue |

## The loop

For each data point:

```mermaid
flowchart TD
    timers["Run timers due before this data point"]
    exchange["1. Exchange processes the data<br/>resting orders may fill"]
    data["2. Data engine caches and publishes it"]
    callbacks["3. Deliver queued callbacks<br/>strategies may send orders"]
    settle["4. Settle the venues<br/>process commands, match, deliver callbacks"]
    more{"More commands due now?"}
    same{"Next data point has the same timestamp?"}
    finish["5. Finish the timestamp<br/>timers, then venue modules"]
    timers --> exchange --> data --> callbacks --> settle --> more
    more -->|yes| settle
    more -->|no| same
    same -->|yes| exchange
    same -->|no| finish --> timers
```

Three rules explain most of the results:

1. **The exchange sees each data point before strategies do.** Orders already resting match against the new price first. An order sent in response to a quote cannot fill as though it had been there earlier.
2. **Everything settles before time moves.** A hedge sent from a fill handler is processed at the same timestamp, and so is any order that follows from it.
3. **Commands wait for callbacks.** A command sent from a handler is processed after the pending callbacks have run, not inside the handler.

The third rule depends on queued callbacks. See [the order handlers run in](runtime.md#the-order-handlers-run-in).

## Simulated exchange

| Part | Job |
| --- | --- |
| `SimulatedExchange` | Accounts, incoming commands, optional latency |
| `OrderMatchingEngine` | One per instrument: keeps the book and matches orders |
| Fill model | Whether a limit order at the touch fills, and whether there is slippage |
| Fee model | Commission per fill |

The fill model has two random settings. Parity runs turn both off with `prob_fill_on_limit = 1.0` and `prob_slippage = 0.0`.

## Repeatability

The same input must give a byte-identical event log. That requires:

- time only from `TestClock`
- a seed for every random source, including event IDs
- no hash-order iteration that can reach output
- explicit handler IDs, so subscribers with equal priority always run in the same order
- a stable order for data points with equal timestamps

The determinism test (`DeterminismReplayTest`, built in phase 2) already runs a scripted session 100 times, and in separate JVMs, and requires identical logs.

## Parity with NautilusTrader

```mermaid
flowchart LR
    catalog[(Deribit catalog)]
    strategy[One Python strategy file]
    java[PumaTrader backtest]
    oracle["NautilusTrader backtest<br/>the oracle"]
    diff{Compare}
    catalog --> java
    catalog --> oracle
    strategy --> java
    strategy --> oracle
    java --> diff
    oracle --> diff
```

| Must match exactly | Compared differently | Not compared |
| --- | --- | --- |
| Fills, timestamps, commissions, final PnL, event order | Prices and quantities: as decimal text, because the oracle uses 16 decimals and we use 9 | Event IDs, which upstream draws at random |

A difference is a bug in one of the two engines. Find out which before changing an expected result.

**Limit of the method:** upstream does not guarantee an order between two strategies subscribed to the same data at the same priority, so it can vary between its own runs. Parity scenarios should therefore use one strategy per instrument.

**Phase 4 is the gate:** no live work until parity passes.

## Sources

- NautilusTrader: [Execution flow](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/backtesting/execution-flow.md), [Fill models](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/backtesting/fill-models.md), [Fill prices and matching](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/backtesting/fill-prices-and-matching.md); `crates/backtest/src/engine.rs` (`replay_data_row`, `settle_venues`)
