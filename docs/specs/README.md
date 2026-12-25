# Specs

One spec per area, named `<area>.md`, written before the area is built. Read the spec for the area you are working on before you change code (CLAUDE.md).

Upstream source is checked out at `~/src/nautilus_trader` (commit `3bc9d273`), outside the repo.

Each spec holds: the Rust modules it ports (paths at upstream commit `3bc9d273`), a short behaviour note, the upstream tests that pin the behaviour, and any deliberate differences from NautilusTrader.

| Area | Spec | Phase |
| --- | --- | --- |
| Core primitives, value types, identifiers, enums, instruments | [`model.md`](model.md) | 1 |
| Order events, the order state machine, orders | [`orders.md`](orders.md) | 1 |
| Positions and PnL | [`positions.md`](positions.md) | 1 |
| Message bus, cache, clock | `kernel.md` (to write) | 2 |
| Python strategy host | `python-host.md` (to write) | 2 |
