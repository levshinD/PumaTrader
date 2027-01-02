# Strategies and the Python host

**Status: actors and `Strategy` are built** ([`kernel.md`](../specs/kernel.md)). Python strategies and actors can use everything that the Java ones can ([`python-host.md`](../specs/python-host.md)). The portfolio, order books and indicators come with later phases.

## Actors and strategies

| Type | Can do |
| --- | --- |
| `DataActor` | Subscribe to data and events, set timers, publish, read the cache |
| `Strategy` | All of that, plus create and manage orders |

A strategy overrides the handlers it needs:

| Handler | Called when |
| --- | --- |
| `onStart`, `onStop` | The strategy starts or stops. Subscribe in `onStart` |
| `onQuote`, `onTrade`, `onBar` | Subscribed market data arrives |
| `onOrderFilled`, `onPositionOpened` and so on, one per event type | One of its orders or positions changes |
| `onOrderEvent`, `onPositionEvent` | The same, for every type, after the specific handler |
| `onTimeEvent` | A timer or alert fires |
| `onMarketExit`, `postMarketExit` | A market exit starts or has ended |

It acts through `submitOrder`, `modifyOrder`, `cancelOrder`, `cancelAllOrders` and `closePosition`. Orders come from an order factory, which gives each one a unique client order ID. Submits and modifies go to the risk engine; cancels go [straight to the execution engine](execution.md).

`marketExit` cancels a strategy's orders and closes its positions, and keeps checking until nothing is left or it runs out of attempts. New orders are denied meanwhile, unless they are reduce-only. Two settings, both off by default:

- `manageStop`: a stop runs a market exit first. `stop()` then returns while the strategy is still running, and the strategy stops when the exit ends.
- `manageGtdExpiry`: the strategy cancels its own GTD orders when they expire, for venues that don't.

Rules for strategy code:

- **Never block.** No network calls, sleeps or file access in a handler: they stop the whole engine.
- **Take time from the strategy's clock,** never from the system.
- **Read engine state; never change it.** All changes go through order commands.
- **Don't rely on running before another strategy** on the same event. If one must follow the other, have the first publish a message.

## Python strategies

Strategies are written in Python. CPython runs **inside the JVM** through [Jep](https://github.com/ninia/jep), and the engine thread calls the Python handlers directly.

```mermaid
flowchart LR
    subgraph jvm[JVM, engine thread]
        host["Java strategy host<br/>puma-python"]
        engine[Bus, cache, risk engine]
        subgraph cpython[CPython through Jep]
            package["pumatrader package"]
            user["Your strategy<br/>numpy, pandas"]
        end
    end
    engine -->|event| host
    host -->|on_quote| package
    package --> user
    user -->|submit_order| package
    package -->|Java call| host
    host -->|SubmitOrder| engine
```

| Option | Why it was or wasn't chosen |
| --- | --- |
| **Jep (chosen)** | Full CPython with numpy and pandas; a direct call, so backtests stay deterministic |
| GraalPy | Fast calls, but packages with C extensions are less certain |
| Separate Python process | Better isolation, but a round trip per event would make backtests very slow |

Design points:

- **Same names as NautilusTrader** (`on_quote`, `submit_order`), so with a thin shim one strategy file can run in both engines. The parity test depends on this.
- **Prices, quantities and money cross as exact values,** never as Python floats.
- **What is missing says so.** Using a part of the API that the engine lacks raises an error that names it, and a handler that would never be called is refused when the strategy loads.
- **One interpreter, one thread.** Jep ties an interpreter to the thread that created it, so the engine thread must create it, use it and close it.
- **A Python exception does not vanish.** It becomes a Java exception that names the strategy and handler and holds the Python traceback. In an event handler it is logged and the run continues; in `on_start` it reaches the caller. `SystemExit` is treated the same way and does not end the engine.
- **A callback costs about 2 µs,** and a handler that submits an order about 20 µs. A handler the strategy does not override is never called.

Two things the engine cannot prevent: a strategy that reads the system time or unseeded random numbers does not repeat exactly, and a crash in a native package ends the whole engine.

To check in phase 4: whether book updates need batching.

## Sources

- NautilusTrader: [Strategies](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/strategies.md), [Actors](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/actors.md), [Python](https://github.com/nautechsystems/nautilus_trader/blob/3bc9d273aa472d18c5b5a9a5ddc0c604e56a234c/docs/concepts/python.md)
