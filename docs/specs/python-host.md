# Spec: Python strategy host

Phase 2, step 8. Module: `puma-python`.
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`.

Python strategies run inside the engine's JVM through [Jep](https://github.com/ninia/jep) 4.4.0, on CPython 3.13. The engine thread calls them directly.

## Steps

| Step | Content |
| --- | --- |
| 8a | The build setup, the host, and one path end to end: a quote in, a market order out |
| 8b | The rest of the strategy API that Java already has |

Both are built. Python has `Strategy` and `DataActor` with everything that the Java classes have: subscriptions, requests, all order and position events, the order factory, every order command, the read-only cache, the clock, and saved state. The package has type stubs.

Later: the portfolio (phase 3), order books (phase 4), indicators (phase 8, but see [open question 9](../design/open-questions.md#9-what-the-parity-strategy-needs)), signals and custom data.

## Rust sources

| Java and Python | Rust |
| --- | --- |
| `PythonStrategy`, `PythonCallbacks`, `pumatrader/trading.py` | `crates/trading/src/python/strategy.rs`, `delivery.rs` |
| `pumatrader/model.py`, which exports `_types.py`, `_events.py`, `_orders.py` and `_instruments.py` | `crates/model/src/python/` |
| `PythonActor`, `pumatrader/common.py`, which exports `_actor.py`, `_cache.py`, `_clock.py`, `_factory.py` and `_logging.py` | `crates/common/src/python/` |
| `pumatrader/*.pyi` | `python/nautilus_trader/*/__init__.pyi` |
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

**Strategies and actors.**

- `load` gives a strategy and `loadActor` an actor. An actor is named after its class unless its config has an `actor_id`.
- `PythonStrategy` is a Java `Strategy` whose hooks call the Python object. To the engine it is no different from a Java strategy, and the callback queue treats it the same.
- Hooks are connected when the strategy is loaded. One that the class does not override never enters Python.
- Without a configured ID, a strategy is named after its Python class, with its order ID tag or `000`.
- The hook names are those of the pinned upstream version: `on_quote`, not v1's `on_quote_tick`.

- Lifecycle methods called before registration raise upstream's `RuntimeError`, as do commands.

**Timers and requests.**

- A timer with a callback calls it with each event, in any state of the strategy. One without sends its events to `on_time_event`, only while the strategy runs. Both are upstream's rules.
- A request's callback gets the request ID once the request has ended, whether it failed or not. It runs after `on_data_response`, even if that hook raised. A reset drops it. In Java, `DataActor.setNextCompletion` sets it before the request is sent, because an answer can come before the request returns.
- `request_join` does the same for a group of requests.

**Values.**

- Orders and positions are live views: an object that a strategy keeps shows later changes.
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
- `NotImplementedError` names what is missing when a strategy calls something the engine does not have yet: portfolio, order books, indicators, signals, custom data, synthetics, option greeks, and trailing, touched or market-to-limit orders. The type stubs leave these out, so a type checker finds them first.
- Instruments, orders and events cannot be built from Python, and values have no `to_dict` or similar methods. `test_signatures.py` lists every missing member.
- The cache is read-only.
- `Order`, `OrderEvent`, `PositionEvent` and `Instrument` are public base classes; upstream has none. `DataResponse.kind` is the type's name.
- The `repr` of a bar, a bar type and an event is not upstream's, which shows Rust's internal form. A `BarType` can be ordered against any other; upstream refuses a standard one against a composite one.
- A timer callback that cannot be called is refused when the timer is set.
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

- `PythonSessionTest`: `everything.py` and `EverythingStrategy.java` are one strategy in two languages. It uses every subscription, request, timer and order command against a simulated venue. Both give an identical timeline of logs, events and commands, with the callback queue on and off, and again on a repeat run.
- `PythonStrategyTest`: the same comparison over 200 quotes, and every lifecycle hook, each kind of failure, stopping, and numpy across reopened hosts.
- `PythonActorTest`: actors, request callbacks, timers, saved state, an error in every order and position hook, and that every Java hook and every field of every event reaches Python.
- `PythonHostTest`: threads, reopening, fresh modules, load errors, and an interrupt in a child process.
- `PythonPackageTest`: runs the functions in `src/test/python/unit`. Among them, `test_signatures.py` compares 1,546 members of upstream's classes with ours and lists by name each one that is missing, and `test_stubs.py` checks the type stubs against the package and against real values.
- `PythonValuesOracleTest`: 4,810 expressions compared with the NautilusTrader wheel.
- `PackagedJarTest`: imports the package from the built jar.

`oracle/python_values.py` and `oracle/python_signatures.py` write the two comparison files. Run them again only when the pinned wheel changes.

### Upstream tests

Where an upstream test needs `BacktestEngine`, the port uses a registered strategy, a recording risk engine and a simulated venue. Many upstream tests are covered by a wider one here, such as the signature tests by `test_signatures.py`.

| File | Ported or covered | Later | Not applicable |
| --- | --- | --- | --- |
| `test_trading.py` | Identity, configs, registration rules, lifecycle, signatures, callbacks, data operations, position event fields | Portfolio; importable configs and IDs given by the trader (phase 4); external order claims; signals; queue and socket states | FX sessions: outside the Deribit scope |
| `test_actor.py` | The same for `DataActor` | Signals, option chains, queue and socket states, IDs given by the backtest engine | DeFi |
| `test_order_factory.py` | All but the order types we lack | Trailing, touched and market-to-limit orders | |

The Rust tests of the bindings:

| File | Ported or covered | Later | Not applicable |
| --- | --- | --- | --- |
| `clock.rs` (17) | Alerts and timers by `datetime` and by nanoseconds, the stop time, cancels, refused datetimes | The live clock (phase 5) | Setting a test clock from Python |
| `cache.rs` (8) | Order list queries | Top of book (phase 4), instrument closes | Building a cache from Python |
| `actor.rs` | Lists of identifiers, requests with callbacks and groups, callbacks on cleanup and on a reset in a hook, a hook that makes the next request, the lifecycle, typed and historical callback matrices, saved state, tracebacks, errors before registration | Indicators, signals, custom data, synthetics, books, queue and socket states, `update_subscriptions` | Rust borrowing, weak references, global registries, DeFi, execution algorithms |
| `strategy.rs` | The same, and order lists, closes, GTD expiry, market exit, a managed stop, the order and position callback matrices, and that an error in a hook does not stop the next one | The same | The same |
