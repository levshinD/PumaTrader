# Design documents

How PumaTrader fits together and why. Start with [`architecture.md`](architecture.md).

| Document | Covers |
| --- | --- |
| [`architecture.md`](architecture.md) | The whole system: modules, threads, data and order flow, differences from NautilusTrader |
| [`runtime.md`](runtime.md) | Clock, message bus, cache, components, and the order in which handlers run |
| [`strategies.md`](strategies.md) | Actors, strategies and the Python host |
| [`execution.md`](execution.md) | Orders, risk, execution, positions and portfolio |
| [`order-workflow.md`](order-workflow.md) | Every order status, event and transition rule, as a reference |
| [`backtest.md`](backtest.md) | The backtest loop, the simulated exchange and the parity test |
| [`live.md`](live.md) | The live node, the inbound queue, the Deribit adapter and reconciliation |
| [`recovery.md`](recovery.md) | The event journal, restart and failure handling |
| [`open-questions.md`](open-questions.md) | Design problems found while writing these, each with a recommendation |

## How these relate to the other documents

| Document | Answers | Wins on |
| --- | --- | --- |
| `docs/design/` | How do the parts work together? | Nothing: it explains, and links to the source |
| [`docs/specs/`](../specs/README.md) | What exactly does this area do, and which upstream tests pin it? | Behaviour |
| [`docs/decisions/`](../decisions/README.md) | Which option was chosen, and why? | Decisions |
| `CLAUDE.md` | What rules must code follow? | Rules |

If a design document disagrees with a spec, an ADR or `CLAUDE.md`, the other document is right and this one needs fixing. Update the design document in the same change that makes it wrong.

## Status labels

Sections are marked with what existed on `main` at `a23879c` (2026-12-27):

- **Built:** in the code, with tests.
- **Planned:** agreed in a spec, an ADR or `CLAUDE.md`, but not written yet.
- **Proposed:** suggested here or in a Proposed ADR. Not agreed yet.

## Sources

The upstream behaviour comes from NautilusTrader's documentation and source at commit `3bc9d273`, the pinned commit. Each document lists the pages it used. The text and diagrams here are our own; NautilusTrader is by Nautech Systems Pty Ltd (see `NOTICE`).
