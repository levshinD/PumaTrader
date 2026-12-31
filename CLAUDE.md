# PumaTrader

PumaTrader is a Java trading engine translated from NautilusTrader's Rust engine into idiomatic Java.
It is licensed LGPL-3.0-only as a derivative of NautilusTrader. Strategies are written in Python.

- **Upstream:** NautilusTrader `develop` at commit `3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c`
  (2026-12-24, Rust workspace 0.71.0, v2 release-candidate line). Port from this commit only.
  Moving to a newer upstream commit is a deliberate decision, recorded in `docs/decisions/`.
- **First scope:** Deribit perpetuals, futures and options; backtest and live.
- **Plan and specs:** `docs/plan.md` is the overall plan. `docs/specs/<area>.md` is the spec for each area.
  Read the spec for the area you are working on before you change code.

## Architecture rules

- The trading core is **one deterministic process**. Never split the data, risk, execution or
  portfolio engines, or the cache, into separate services.
- **One engine thread** owns all trading state: orders, positions, accounts, risk state and the cache.
  No other thread reads or writes that state.
- The **LMAX Disruptor** is the inbound bus. Adapters and other producers publish into it, and only
  the engine thread consumes from it. In backtest, the data iterator calls the engine directly with no queue.
- Network I/O (WebSocket, HTTP) runs on **virtual threads** inside adapters. Adapters parse venue
  messages and publish events. They never touch engine state.
- **No Spring on the hot path.** Spring Boot appears only in `puma-boot` (config, health checks,
  metrics) and in the services outside the core.
- Python strategies run **in-process through Jep**, called on the engine thread. They never run over the network.
- Services outside the core get data from the event journal (Chronicle Queue or Aeron for
  low-latency streams, Kafka for the rest). They send commands back only through the core's command API.

## Determinism rules

- The core never reads wall-clock time (`System.currentTimeMillis`, `Instant.now`, `System.nanoTime`).
  Time comes only from `Clock` (`TestClock` in backtest, `LiveClock` in live).
- Never iterate a `HashMap` or `HashSet` where the order can reach output, events or logs.
  Use `LinkedHashMap`, sorted maps or explicit sorting.
- Every random source takes an explicit seed.
- Never use `Object.hashCode` or identity hashes for anything that affects behaviour.

## Value types

- `Price` and `Money` hold a `long` raw value and a `byte` precision, with up to 9 decimals.
  This is NautilusTrader's standard precision.
- `Quantity` stores a non-negative `long` raw value. Check that it stays non-negative on every operation.
- Never use `double` or `BigDecimal` in engine arithmetic. Convert only at the edges: parsing venue
  messages, display, and the Python boundary. `BigDecimal` is allowed in test code as a reference.
- Derived values (average prices, notional, PnL, margin rates) use `io.pumatrader.core.Decimal`, which
  reproduces `rust_decimal` 1.43.0 exactly, because NautilusTrader computes them with `rust_decimal`
  (ADR 0004). It is the only non-fixed-point number type allowed in engine arithmetic. Keep it off
  market data hot paths, and compute unrealized PnL lazily, not on every quote.
- Any change to `Decimal` must pass `DecimalVectorTest`, which replays vectors from real `rust_decimal`
  (`oracle/decimal-vectors`). Regenerate the vectors only when the pinned `rust_decimal` version changes.
- The one allowed `double` in the model is `Position.realizedReturn`, a reporting ratio, as upstream.
- Timestamps are `long` nanoseconds since the Unix epoch (`UnixNanos`).
- Value types are immutable records. On hot paths (book deltas, quotes), use the documented
  flyweights instead of allocating.

## Porting from Rust

Port **behaviour, not syntax**. Read the Rust module and its tests, write a short behaviour note
in the PR or the spec, then implement it the Java way. Line-by-line conversion produces
Rust-shaped Java and is not accepted.

| Rust | Java |
| --- | --- |
| `enum` with data | `sealed interface` with `record` implementations |
| `enum` without data | Java `enum` |
| `trait` | `interface` (with default methods where Rust has default impls) |
| `match` | `switch` with pattern matching; keep it exhaustive with no `default` on sealed types |
| `Result<T, E>` | Exceptions for programming or invariant errors; a small `Result` type for expected venue failures |
| `Option<T>` | `@Nullable` fields inside the core; `Optional` only in public APIs |
| Ownership and borrowing | The single engine thread owns the state; messages between threads are immutable |
| `Rc<RefCell<…>>` shared state | Owned by one component, which others reach through the cache or the bus |
| `#[cfg(test)]` tests | JUnit 5 tests in the module's `src/test`; port the upstream tests that cover behaviour |
| Builders and `Default` | Static factory methods or records with compact constructors that validate. Types with many optional terms (instruments) are final classes with a builder whose `build()` validates |

Upstream Rust tests are part of the spec. Port the ones that pin behaviour, and keep their intent.

## License and attribution (LGPL-3.0-only)

- The repo root holds `LICENSE` (the LGPL-3.0 text) and `NOTICE` (naming NautilusTrader and
  Nautech Systems Pty Ltd as the original authors).
- Every **ported** Java file starts with this header, with the real Rust path filled in:

```java
// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/<crate>/src/<path>.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------
```

- New files with no upstream source use the same header without the "Derived from" and "Ported from" lines.
- Never remove or change upstream copyright notices.
- Do not use "nautilus" in any module, package or artifact name (NautilusTrader trademark policy).

## Modules

| Module | Contents |
| --- | --- |
| `puma-core` | `UnixNanos`, UUIDs, `Clock`, timers, correctness checks |
| `puma-model` | Identifiers, value types, instruments, orders, events, positions, order book |
| `puma-common` | Message bus, cache, actor and component lifecycle, logging |
| `puma-data` | Data engine, subscriptions, bar aggregation |
| `puma-execution` | Execution engine, matching engine, reconciliation |
| `puma-risk` | Risk engine |
| `puma-portfolio` | Accounts, margin, PnL |
| `puma-trading` | `Strategy` base class, order factory |
| `puma-python` | Jep host and the bindings behind the `pumatrader` Python package |
| `puma-backtest` | Backtest engine, simulated exchange, fill and fee models |
| `puma-live` | Kernel, live node, Disruptor wiring, startup reconciliation |
| `puma-persistence` | Parquet catalog reader, event journal |
| `puma-adapter-deribit` | Deribit JSON-RPC client, subscriptions, order operations, rate limiter |
| `puma-boot` | Thin Spring Boot wrapper: config, health checks, metrics |
| `puma-testkit` | Stubs, scenario builder, parity harness |

- Dependencies point downward only: `model` → `core`, `common` → `model`, and so on. ArchUnit tests enforce this.
- `puma-model` and `puma-core` depend on no other module and on no framework.
- The base Java package is `io.pumatrader.<module>`.

## Build and test

- Java 25 (Temurin) and Gradle with the Kotlin DSL and a version catalog (`gradle/libs.versions.toml`).
  Pin the toolchain in the build: `java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }`.

```bash
./gradlew build                      # compile, Error Prone + NullAway, all tests
./gradlew :puma-model:test           # one module's tests
./gradlew pitest                     # mutation tests
./gradlew :puma-common:jmh           # benchmarks for one module
./gradlew parityTest                 # backtest parity against NautilusTrader
```

- The build needs [uv](https://docs.astral.sh/uv/), Python 3.13 and a C compiler: Gradle creates the
  engine's own Python environment in `puma-python/.venv` from the hashed `requirements.txt`.
- The oracle is the NautilusTrader v2 release candidate in a separate Python 3.13 environment under
  `oracle/`, set up with `uv pip install --pre nautilus_trader`. Never install it into the Jep environment.

## Parity requirement

- Any change to matching, fills, fees, accounting, the order state machine or the event order must
  pass `parityTest`. Fills, timestamps, commissions and final PnL must match NautilusTrader exactly
  on the reference Deribit catalog.
- Parity runs use deterministic fill settings: `prob_fill_on_limit = 1.0` and `prob_slippage = 0.0`.
- A parity difference is a bug in one of the two engines. Find which before changing either expected result.

## Workflow

- Work on **one module or spec per session**.
- For anything beyond a small fix, **propose a plan first** and wait for approval before writing code.
- **Run the affected module's tests before showing a diff.** Run `./gradlew build` before calling work done.
- Add or update tests with every behaviour change. Property tests (jqwik) cover value types and
  the order state machine.
- When a decision changes, update `docs/plan.md` or the spec in the same change, so later sessions
  do not follow old guidance.
- Never weaken, skip or delete a test to make a build pass.
- Changes reach `main` only through a pull request from a branch. The `build` check (`ci.yml`) must
  pass before a merge (ADR 0005). Never push to `main` directly, and never merge without the user's OK.
- Releases come from tags `v<major>.<minor>.<patch>`; `release.yml` builds and publishes them.
