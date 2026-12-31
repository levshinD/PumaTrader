# Oracle: NautilusTrader as the comparison engine

The oracle runs NautilusTrader backtests and exports their results, so the Java engine's results can be diffed against them. It lives in its own Python 3.13 environment. Never install it into the Jep environment.

## Setup

```bash
brew install uv
uv venv oracle/.venv --python 3.13
VIRTUAL_ENV=oracle/.venv uv pip install -r oracle/requirements.txt
```

`requirements.txt` pins `nautilus-trader==2.0.0rc11`. Upgrading it is a deliberate decision: record it in `docs/decisions/`.

## Runs

| Script | Strategy and data | Output |
| --- | --- | --- |
| `run_example.py` | Upstream EMA-cross example (`strategies/ema_cross.py`) on Binance ETHUSDT trade ticks, 250-tick bars | `output/ema_cross_ethusdt/{fills,positions,account}.csv` |

```bash
oracle/.venv/bin/python oracle/run_example.py
```

Test data is downloaded from the NautilusTrader GitHub repository at the release tag of the installed wheel.

## Order event strings

`order_event_strings.py` writes NautilusTrader's `str` and `repr` of every order event, one case per row, for `puma-model`'s `OrderEventStringsTest`:

```bash
oracle/.venv/bin/python -I oracle/order_event_strings.py > puma-model/src/test/resources/oracle/order-event-strings.tsv
```

The Java test builds the same event for each case name, so change both together.

## Order sequences

`order_sequences.py` runs scripted event sequences through NautilusTrader's four order types and writes the order's state after every step, for `puma-model`'s `OrderSequenceOracleTest`:

```bash
oracle/.venv/bin/python -I oracle/order_sequences.py > puma-model/src/test/resources/oracle/order-sequences.tsv
```

The Java test parses the same action syntax, described in the script. Where the installed wheel is behind the pinned upstream commit, `puma-model/src/test/resources/oracle/order-sequences-pinned.tsv` overrides the oracle row and names the upstream tests that pin the result. After upgrading the oracle, regenerate the file and drop the override rows the test reports as stale.

## Position sequences

`position_sequences.py` runs scripted fill sequences through NautilusTrader's `Position` on Deribit instruments and writes the position's state after every fill, for `puma-model`'s `PositionSequenceOracleTest`:

```bash
oracle/.venv/bin/python -I oracle/position_sequences.py > puma-model/src/test/resources/oracle/position-sequences.tsv
```

The script's docstring describes the columns and how money is compared across the wheel's high precision and the model's standard precision. The Java test builds the same instruments under the same names, so change both together.

## Data strings

`data_strings.py` builds market data values in NautilusTrader (bar specifications, bar types, quotes, trades, bars, mark, index and funding updates) and writes their display strings, derived values and error messages, for `puma-model`'s `DataStringsTest`:

```bash
oracle/.venv/bin/python -I oracle/data_strings.py > puma-model/src/test/resources/oracle/data-strings.tsv
```

The script's docstring describes the rows. As for order sequences, `data-strings-pinned.tsv` overrides the rows where the wheel is behind the pinned commit, and the test reports overrides that have gone stale.

## Message bus cases

`msgbus_cases.py` drives NautilusTrader's message bus (the Rust bus, through Python): whether a pattern receives a topic, and which handlers each publish of seeded subscribe, unsubscribe and publish scripts reaches, in order, for `puma-common`'s `MessageBusOracleTest`:

```bash
oracle/.venv/bin/python -I oracle/msgbus_cases.py > puma-common/src/test/resources/oracle/msgbus-cases.tsv
```

The wheel's Python handlers get IDs from their address, so a pattern is held by one handler at a time and the ID never decides the order. All the wheel's buses share one thread-local bus; the script disposes it between cases. The wheel's `dispose` did not reset `pub_count` in a probe, while the pinned source's `test_dispose_resets_counters` says it should; the cases compare no counters.

## Python values

`python_values.py` evaluates 4,718 Python expressions on NautilusTrader's value types (arithmetic, comparisons, conversions, constructors and errors) and writes each result's type and text, for `puma-python`'s `PythonValuesOracleTest`:

```bash
oracle/.venv/bin/python -I oracle/python_values.py > puma-python/src/test/resources/oracle/python-values.tsv
```

The wheel makes floats from 16 decimals and PumaTrader from 9, so the test compares floats within a relative 1e-9. Errors compare by type, and by message where the message is part of the ported Python layer.

## Decimal vectors

`decimal-vectors/` is a Rust program pinned to `rust_decimal = 1.43.0`, the version NautilusTrader uses. It writes the test vectors that `puma-core`'s `DecimalVectorTest` replays (ADR 0004). Its `rust-toolchain.toml` pins Rust 1.101.0, which rustup installs for that folder only.

```bash
cd oracle/decimal-vectors
cargo run -q --release -- 5000 | gzip -9n > ../../puma-core/src/test/resources/decimal/rust_decimal-1.43.0.csv.gz
```

The seed is fixed, so the output is the same on every run.

## Notes for the parity harness

- Two runs give identical output apart from UUIDs (`init_id`, event ids), which are random. Mask UUIDs, or compare on deterministic ids such as `client_order_id`, when diffing.
- The wheel is the `2.0.0rc11` release, while the Java port is pinned to `develop` at `3bc9d273`. Check that the two agree on the behaviour under test before you read a parity difference as a Java bug.
- The wheel may default to high precision (16 decimals); PumaTrader uses 9 (ADR 0002). Settle how values are compared before phase 4.
