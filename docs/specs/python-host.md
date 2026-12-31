# Spec: Python strategy host

Phase 2, step 8. Module: `puma-python`.
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`.

Python strategies run inside the engine's JVM through [Jep](https://github.com/ninia/jep) 4.4.0, on CPython 3.13. The engine thread calls them directly.

## Steps

| Step | Content |
| --- | --- |
| 8a | The build setup, the host, and one path end to end: a quote in, a market order out |
| 8b | The rest of the strategy API that Java already has |

8a gives strategies: `Strategy`, `StrategyConfig`, the lifecycle hooks, `on_quote`, `subscribe_quotes`, `unsubscribe_quotes`, `order_factory.market`, `submit_order`, `stop`, `log`, the identifiers and enums, `Currency`, `Price`, `Quantity`, `Money` and `QuoteTick`.

8b adds: `DataActor`; the other data subscriptions, requests and hooks; order and position events; the whole order factory; modify, cancel, close, query and market exit; the read-only cache; the clock, with timers that call a Python function; `on_save` and `on_load`; type stubs.

Later: the portfolio (phase 3), order books (phase 4), indicators (phase 8, but see [open question 9](../design/open-questions.md#9-what-the-parity-strategy-needs)), signals and custom data.

## Rust sources

| Java and Python | Rust |
| --- | --- |
| `PythonStrategy`, `pumatrader/trading.py` | `crates/trading/src/python/strategy.rs`, `delivery.rs` |
| `pumatrader/model.py` | `crates/model/src/python/` (`types`, `identifiers`, `enums`, `data/quote.rs`, `orders/market.rs`) |
| `pumatrader/common.py` | `crates/common/src/python/` |
| `PythonHost`, `PythonRuntime`, `pumatrader/_host.py`, `pumatrader/_java.py` | None: upstream uses PyO3 |

## Build

`./gradlew :puma-python:pythonEnvironment` creates `puma-python/.venv` with uv, from `requirements.txt`, which pins every package with its hash. Every test, benchmark and mutation task of the module depends on it, and so does `./gradlew build`.

- It needs `uv`, Python 3.13 and a C compiler on the `PATH`: Jep has no binary packages and is built against the toolchain's JDK. If any is missing, the build fails and says so. The Python tests are never skipped.
- To change a package, edit `requirements.in` and run the command in its first lines. The Jep version there must equal the one in `gradle/libs.versions.toml`.
- CI uses the Python of `actions/setup-python`, which has the shared `libpython` that Jep loads.
- The `pumatrader` package travels in the module's jar, and Python imports it from there.
- A JVM that opens the host needs `--enable-native-access=ALL-UNNAMED` and `-Dpumatrader.python.environment=<path of the .venv>`.

## Behaviour

**The host.**

- One open `PythonHost` per process, on one thread: the engine thread opens it, uses it and closes it. Any other thread gets an `IllegalStateException`. After a close another host can open, on any thread, with the same environment.
- Python ignores `PYTHON*` environment variables and the user's own packages, writes no bytecode and installs no signal handlers, so Ctrl+C still runs the JVM's shutdown hooks. Its hash seed is fixed at 0, so the order of a set repeats between runs.
- `load` takes a file, a class name, and optionally a config class and its values. The file, and modules it imports from its own directory, are loaded afresh for each host. State inside installed packages, such as numpy's, does carry over within a process.

**Strategies.**

- `PythonStrategy` is a Java `Strategy` whose hooks call the Python object. To the engine it is no different from a Java strategy, and the callback queue treats it the same.
- Hooks are connected when the strategy is loaded. One that the class does not override never enters Python.
- Without a configured ID, a strategy is named after its Python class, with its order ID tag or `000`.
- The hook names are those of the pinned upstream version: `on_quote`, not v1's `on_quote_tick`.

**Values.**

- Python objects are read-only wrappers of the Java ones. Arithmetic runs in Java, so there is one implementation. A field that never changes is read from Java once, when first used.
- Exact numbers cross as `decimal.Decimal` or as integers, never as floats.
- Operators, conversions, `repr` and error types are upstream's.

**Errors.**

- A Python error becomes a `PythonExecutionException` with the strategy, the hook and the full traceback. From there it is handled as a Java strategy's exception is: logged for an event, and thrown to the caller for `on_start` and the other lifecycle hooks.
- `SystemExit` and `KeyboardInterrupt` are treated the same way. The Python side catches them and returns the failure as a value, because Jep calls C's `exit()`, which ends the engine, if a `SystemExit` reaches it.
- A Java exception in a command becomes a Python one with the same message, which the strategy may catch. A Java `Error` passes through strategy code as a `BaseException` and leaves Python unchanged, so an engine fault is not mistaken for a strategy's.

## Differences from NautilusTrader

- Overriding a hook that the engine does not call yet is refused at load with `NotImplementedError`. The strategy would otherwise wait for an event that never comes. `external_order_instrument_ids` is refused for the same reason.
- Hooks are connected at load, so replacing a method on the object later has no effect.
- Logging before registration raises `RuntimeError`; upstream logs. `Logger` has no `color`.
- A strategy without a tag is `Name-000` before registration as well as after.
- Raw values have 9 decimals (ADR 0002). `from_raw` takes 9-decimal values.
- A config that is not a `StrategyConfig` gives the engine only `strategy_id`, `order_id_tag`, `log_events` and `log_commands`.

## Limits

- `os._exit`, or a crash in a native package, ends the engine. Recovery (phase 6) covers this.
- The engine cannot stop a strategy from reading the system time or unseeded random numbers, so such a strategy does not repeat exactly.
- Two strategies in different directories cannot each have a helper module of the same name: the first one loaded is used for both.

## Speed

`./gradlew :puma-python:jmh`, from publishing a quote until the strategy has handled it. Apple silicon Mac, Java 25, 2026-12-31, one fork, five iterations of one second:

| Handler | Java | Python |
| --- | ---: | ---: |
| Does nothing | 7 ns | 2.2 µs |
| Subtracts the bid from the ask | 11 ns | 10.3 µs |
| Builds and submits a market order | 0.9 µs | 20.0 µs |

The cost is per call between the languages, about 1 to 2 µs each. The Java submit figure is noisy (± 0.5 µs), because every order stays in the cache.

## Tests

- `PythonStrategyTest`: a strategy written in both languages gives an identical timeline of logs, events and commands over 200 quotes, with the callback queue on and off, and again on a repeat run. Also every lifecycle hook, each kind of failure, the order factory, stopping, and numpy across reopened hosts.
- `PythonHostTest`: threads, reopening, fresh modules, load errors, and an interrupt in a child process.
- `PythonPackageTest`: runs the functions of `src/test/python/unit/test_package.py`.
- `PythonValuesOracleTest`: 4,718 expressions compared with the NautilusTrader wheel (`oracle/python_values.py`).
- `PackagedJarTest`: imports the package from the built jar.

### Upstream tests

Upstream has 104 Python tests in three files. Where one needs `BacktestEngine`, the port uses a registered strategy and a recording risk engine.

| File | 8a | 8b | Later or skipped |
| --- | --- | --- | --- |
| `test_trading.py` (58) | 16: default and configured IDs (3), plain configs (2), the unset tag, the tag separator (2), construction (2), config defaults and values (2), the order factory before and after registration (3), subscriptions before registration, overridden lifecycle hooks | 20: clock and cache access, order list IDs, the other lifecycle methods, signatures, callbacks and data operations, `shutdown_system`, position event fields | 22: portfolio (6), FX sessions (7), importable configs (3), IDs and double registration in the trader (3), queue and socket state, signals, external order claims |
| `test_actor.py` (36) | None: `DataActor` is 8b | 23 | 13: signals (5), queue and socket state (4), option chains (2), DeFi, IDs in the backtest engine |
| `test_order_factory.py` (10) | 2: read-only identity, no count setters | 7 | 1: trailing stops |

Many of upstream's Rust tests of the bindings cover Rust borrowing and PyO3 registration, which have no Java equivalent. 8a ports the behaviour of these from `strategy.rs`: the kept config object, the lifecycle dispatch, the traceback of a callback error, and `stop` from `on_start`, with `manage_stop` and without. 8b sorts the rest (`actor.rs`, `clock.rs`, `cache.rs` and the event matrices of `strategy.rs`) test by test before its code starts.
