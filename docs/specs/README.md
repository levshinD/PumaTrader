# Specs

One spec per area, named `<area>.md`, written before the area is built. Read the spec for the area you are working on before you change code (CLAUDE.md).

Upstream source is checked out at `~/src/nautilus_trader` (commit `3bc9d273`), outside the repo.

Each spec holds: the Rust modules it ports (paths at upstream commit `3bc9d273`), a short behaviour note, the upstream tests that pin the behaviour, and any deliberate differences from NautilusTrader.

| Area | Spec | Phase |
| --- | --- | --- |
| Core primitives, value types, identifiers, enums, instruments | [`model.md`](model.md) | 1 |
| Order events, the order state machine, orders | [`orders.md`](orders.md) | 1 |
| Positions and PnL | [`positions.md`](positions.md) | 1 |
| Market data types (quotes, trades, bars, mark, index and funding prices) | [`data.md`](data.md) | 2 |
| Clock and timers (`TestClock`, `LiveClock`, time events) | [`clock.md`](clock.md) | 2 |
| Message bus (publish and subscribe, endpoints, responses, tap) | [`msgbus.md`](msgbus.md) | 2 |
| Cache (instruments, market data; orders and positions in 5b) | [`cache.md`](cache.md) | 2 |
| Clock, message bus, cache, components, actors, strategy | [`kernel.md`](kernel.md) | 2 |
| Python strategy host | [`python-host.md`](python-host.md) | 2 |
