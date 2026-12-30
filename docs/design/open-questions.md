# Open design questions

Problems found while writing these documents. None is decided. Settle each one in a spec or an ADR, then remove it from here.

| # | Question | Needed by |
| --- | --- | --- |
| [1](#1-queued-callbacks) | Should callbacks into strategies be queued? | Phase 2 step 6b |
| [2](#2-one-inbound-ring-or-two) | One inbound ring or two? | Phase 5 |
| [3](#3-where-the-shared-kernel-lives) | Which module holds the shared kernel? | Phase 4 |
| [4](#4-how-risk-reads-the-portfolio) | How does the risk engine read portfolio state? | Phase 3 |
| [5](#5-what-runs-a-python-backtest) | Which module runs a Python backtest? | Phase 4 |
| [6](#6-protecting-live-orders-and-positions) | How are cached orders protected from strategies? | Phase 2 step 7 |
| [7](#7-journal-durability) | Must a journal write finish before an order is sent? | Phase 6 |
| [8](#8-when-a-strategy-throws) | What happens when a strategy throws? | Phase 2 step 6b |

## 1. Queued callbacks

**Problem.** Upstream queues callbacks into actors and strategies for the whole of a backtest or live run, for Rust and Python alike:

- `crates/backtest/src/engine.rs:839`: `with_queued_callbacks` wraps `run` and `end`
- `crates/live/src/node/mod.rs:1090`: `run_with_mode`

The local checkout is sparse and holds neither crate, so a search there finds the switch only in Python bindings and tests, and suggests that queueing is just for Python. [`kernel.md`](../specs/kernel.md) (step 6a) currently says that, and leaves queueing to step 8. It needs correcting before step 6b.

**Why it matters.** Queueing changes the order in which strategies see events and send orders, so it can change fills.

**Recommendation.** Port the ordering rules in step 6b, together with the actor: publication order, cause before effect, no nesting, and checking that the component is running both on arrival and on delivery. Use a plain `ArrayDeque`; skip the parts that exist for Rust borrows. Add `crates/backtest` and `crates/live` to the sparse checkout.

## 2. One inbound ring or two?

**Problem.** ADR 0001 proposes one Disruptor ring. In one ring, a fill waits behind every quote queued before it. When the ring is full, the adapter waits, so a flood of quotes could also hold up fills.

**Recommendation.** Two rings: a small one for time events, execution events and control commands, and a large one for market data. The engine thread empties the first before taking a batch from the second. The Disruptor's `EventPoller` lets one thread read several rings. Two details need a prototype: how the thread sleeps when *both* rings are empty, and limiting the data batch so a fill never waits long. The order between the two rings then depends on timing, so the journal must record the order in which the engine took the events. Settle this in ADR 0001 before accepting it.

## 3. Where the shared kernel lives

**Problem.** Something has to create and connect the clock, bus, cache and engines for both backtest and live. `CLAUDE.md` puts the kernel in `puma-live`, but `puma-backtest` may not depend on `puma-live`. Upstream has a separate `system` crate that both use.

**Recommendation.** Add a `puma-system` module between `puma-trading` and the two runtimes. Putting it in `puma-trading` also works and needs no new module, but it mixes the strategy API with engine wiring.

## 4. How risk reads the portfolio

**Problem.** Upstream's risk engine holds a `Portfolio` and its crate depends on `portfolio` and `execution`. Here `ModuleLayeringTest` lets `puma-risk` use only `common`, `model` and `core`.

**Recommendation.** Define a small read-only `PortfolioView` interface in `puma-common`, as `CacheView` is, and have `puma-portfolio` implement it. This keeps the module rules unchanged. Check in the phase 3 spec which portfolio values the risk engine actually reads.

## 5. What runs a Python backtest?

**Problem.** The parity test runs a Python strategy in a backtest, but `puma-backtest` and `puma-python` cannot see each other, and `puma-boot` does not depend on `puma-backtest`. Only the tests in `puma-testkit` see both. That is enough for parity, but a user would have nothing to run.

**Recommendation.** Keep both modules as they are and add a small application module that depends on both, with a command-line entry point.

## 6. Protecting live orders and positions

**Problem.** `ComponentBase.cache()` returns the writable `Cache`, so a strategy could change engine state directly, although [`cache.md`](../specs/cache.md) says components get only `CacheView`. `CacheView` alone would not be enough: it returns the engine's own `Order` and `Position` objects, and their `apply` and `setOrderListId` methods are public. A strategy that calls one corrupts engine state without any error.

**Options.** Return read-only interfaces (`OrderView`, `PositionView`); copy on every read, which costs allocation; or rely on the Javadoc, as now.

**Recommendation.** Give actors and strategies `CacheView`, and have it return read-only interfaces. Do it before `Strategy` is written, because changing its return types later breaks user code. The Python wrapper should expose only read methods in any case.

## 7. Journal durability

**Problem.** An order can be sent before its journal entry is safely on disk.

**Options.** Write in the background, as upstream does; or wait for the disk before each send.

**Recommendation.** Write in the background and rely on reconciliation, but measure a synchronous append in the ADR 0003 prototype. If it is cheap enough at our order rates, offer it as a setting.

## 8. When a strategy throws

**Problem.** Nothing yet says what happens when a handler throws: ignore it and continue, stop that strategy, or stop the node.

**Recommendation.** In a backtest, end the run with the error, since results after a failed handler mean nothing. In live, move that strategy to `FAULTED`, log the error, and leave its open orders for the operator, with a setting to stop the whole node instead. Check upstream's own behaviour first, because the backtest half affects parity.
