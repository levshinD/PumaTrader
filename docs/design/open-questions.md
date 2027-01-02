# Open design questions

Problems found while writing these documents. None is decided. Settle each one in a spec or an ADR, then remove it from here. The rest keep their numbers. Questions 1, 6 and 8 were settled on 2026-12-29 in [`kernel.md`](../specs/kernel.md#settled-before-step-7c).

| # | Question | Needed by |
| --- | --- | --- |
| [2](#2-one-inbound-ring-or-two) | One inbound ring or two? | Phase 5 |
| [3](#3-where-the-shared-kernel-lives) | Which module holds the shared kernel? | Phase 4 |
| [4](#4-how-risk-reads-the-portfolio) | How does the risk engine read portfolio state? | Phase 3 |
| [5](#5-what-runs-a-python-backtest) | Which module runs a Python backtest? | Phase 4 |
| [7](#7-journal-durability) | Must a journal write finish before an order is sent? | Phase 6 |
| [9](#9-what-the-parity-strategy-needs) | When does the EMA indicator arrive? | Phase 4 |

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

## 7. Journal durability

**Problem.** An order can be sent before its journal entry is safely on disk.

**Options.** Write in the background, as upstream does; or wait for the disk before each send.

**Recommendation.** Write in the background and rely on reconciliation, but measure a synchronous append in the ADR 0003 prototype. If it is cheap enough at our order rates, offer it as a setting.

## 9. What the parity strategy needs

**Problem.** The phase 4 parity test runs an EMA cross strategy, which reads the portfolio and an exponential moving average. The portfolio comes in phase 3, but indicators are planned for phase 8.

**Recommendation.** Port the EMA indicator, and the part of the actor that feeds registered indicators before the handlers, in phase 4. Leave the other indicators in phase 8.
