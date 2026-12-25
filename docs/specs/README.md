# Specs

One spec per area, named `<area>.md`, written before the area is built. Read the spec for the area you are working on before you change code (CLAUDE.md).

Each spec holds: the Rust modules it ports (paths at upstream commit `3bc9d273`), a short behaviour note, the upstream tests that pin the behaviour, and any deliberate differences from NautilusTrader.

| Area | Spec | Phase |
| --- | --- | --- |
| Value types, identifiers, instruments | `model.md` (to write) | 1 |
| Orders and the order state machine | `orders.md` (to write) | 1 |
| Positions and PnL | `positions.md` (to write) | 1 |
| Message bus, cache, clock | `kernel.md` (to write) | 2 |
| Python strategy host | `python-host.md` (to write) | 2 |
