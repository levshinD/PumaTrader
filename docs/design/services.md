# Services around the core

**Status: planned, phases 6 to 8. Nothing here is built.** Links marked *proposed* are suggestions that no spec or ADR has agreed yet.

PumaTrader is one trading process with services around it. The data, risk, execution and portfolio engines are **not** services: they share one thread and one cache ([why](architecture.md#the-central-idea-one-engine-thread)). Only work that can lag or fail without affecting trading becomes a service.

## Overview

Services read the core's data from **Chronicle Queue**: files on disk that other processes on the same machine read directly. There is no message broker to run.

```mermaid
flowchart TB
    browser["Web dashboard<br/>(browser)"]

    subgraph host["One machine"]
        api["API service"]

        subgraph core["Trading core, one process"]
            cmd["Command API"]
            engine["Engine thread<br/>strategies, risk, execution,<br/>portfolio, cache"]
            adapter["Deribit adapter"]
        end

        journal[("Event journal<br/>Chronicle Queue")]
        market[("Market data queue<br/>Chronicle Queue<br/>(proposed)")]

        monitor["Risk monitoring<br/>and alerts"]
        reporting["Reporting<br/>and PnL"]
        manage["User and strategy<br/>management"]
        reference["Reference<br/>data"]
        history["Historical<br/>market data"]
    end

    venue[("Deribit")]
    pg[("PostgreSQL")]
    parquet[("Parquet<br/>catalog")]

    browser <-->|"REST, WebSocket"| api
    api ==>|"commands"| cmd
    cmd ==>|"inbound queue"| engine
    adapter -->|"inbound queue"| engine
    engine -->|"orders"| adapter
    adapter <-->|"WebSocket, HTTP"| venue
    engine -->|"append"| journal
    adapter -->|"append"| market
    journal --> api
    journal --> monitor
    journal --> reporting
    journal --> manage
    market --> api
    market --> monitor
    market --> reference
    market --> history
    reporting --> pg
    history --> parquet
```

Data flows **out** through the two queues. Commands come **in** through one door, the command API (thick arrows). No service calls an engine or reads the cache.

## The two queues

| Queue | Holds | Written by | If it cannot be written |
| --- | --- | --- | --- |
| Event journal | Commands and events that change trading state ([list](recovery.md#the-event-journal)) | Engine thread | The core stops taking new risk, then stops ([recovery](recovery.md#failures)) |
| Market data (proposed) | Quotes, trades, book changes, mark and index prices, instruments | Adapter threads | Recording stops and an alert is raised; trading continues |

They are separate because the journal must stay small and complete to restart from, while market data is large and can be deleted once it is in Parquet. Writing it from the adapter keeps the work off the engine thread.

## The services

| Service | Does | Reads | Phase |
| --- | --- | --- | --- |
| API service | Serves the dashboard; passes on commands such as the kill switch | Both | 6 |
| Risk monitoring | Exposure, limit breaches, alerts. It watches; the risk engine in the core does the blocking | Both | 6 |
| Reporting and PnL | Fills, positions, daily PnL, trade reports | Journal | 6 |
| Reference data | Instruments, expiries, contract terms | Market data | 7 |
| Historical market data | Records live data to Parquet for backtests | Market data | 8 |
| User and strategy management | Accounts, strategy deployment and settings | Journal | 8 |

## How they communicate

| Link | Transport | If the receiver is down |
| --- | --- | --- |
| Core → services | Chronicle Queue; each service has its own *named tailer*, a saved read position | It carries on from its saved position; trading continues |
| Dashboard → API service | REST for queries, WebSocket or server-sent events for updates | No screens; trading continues |
| API service → core | gRPC (proposed) | No remote commands, so the core host needs a local kill switch too |

Every service sees every message, in the order it was written. A slow service falls behind on its own, without slowing the core or the others.

## An event going out

```mermaid
sequenceDiagram
    participant E as Engine thread
    participant J as Event journal
    participant A as API service
    participant P as Reporting
    participant D as PostgreSQL
    E->>J: append OrderFilled, seq 1042
    Note over E: carries on, waits for no service
    par API service reads
        J-->>A: seq 1042
        A->>A: update its view, push to the dashboard
    and Reporting reads
        J-->>P: seq 1042
        P->>D: save fill and seq together, skip if already saved
        P->>J: move its saved position
    end
```

If Reporting stops after saving but before moving its position, it reads the same event again after a restart. Saving the sequence number with the data makes that harmless (proposed).

## A command coming in

```mermaid
sequenceDiagram
    actor U as User
    participant A as API service
    participant C as Command API
    participant Q as Inbound queue
    participant E as Engine thread
    participant J as Event journal
    U->>A: press kill switch
    A->>A: check login and permission
    A->>C: command with unique ID
    C->>Q: publish
    C-->>A: accepted, not yet done
    Q->>E: process in order
    E->>E: halt trading, send cancels
    E->>J: append the command and its results
    J-->>A: result events
    A-->>U: show halted
```

- "Accepted" means only that the command is queued. The dashboard shows the result when the event comes back.
- The unique ID makes a retry safe: the core ignores an ID it has already handled.
- Commands do not go through a Chronicle queue. The API service learns at once if the core is down, and a restarted core cannot act on an old command left in a file (proposed).

## Limits of Chronicle Queue

- **One machine.** The open-source edition cannot share a queue between machines, and network drives are not supported. Replication needs the paid Enterprise edition. The dashboard and PostgreSQL can still run elsewhere.
- **Files are kept until we delete them.** We need a cleanup job that deletes a file only after every service has read it, and an alert when the disk fills.
- **Java 25** is supported from `chronicle-bom` 2026.20. The JVM needs several `--add-opens` and `--add-exports` flags.

## To settle before phase 6

1. **Accept Chronicle Queue as the journal** in [ADR 0003](../decisions/0003-event-journal.md), which prefers it but first asks for an append benchmark and a kill-and-replay test.
2. **Specify the market data queue:** contents, how long it is kept, and what happens under load.
3. **Specify the command API:** commands, transport, authentication and duplicate handling.
4. **If services must leave the machine,** choose between Chronicle Enterprise and a small forwarder, for example over Aeron.

## Sources

- PumaTrader: `CLAUDE.md` (architecture rules), [`architecture.md`](architecture.md), [`recovery.md`](recovery.md), [ADR 0003](../decisions/0003-event-journal.md)
- Chronicle: [Queue README](https://github.com/OpenHFT/Chronicle-Queue/blob/ea/README.adoc), [Java version support](https://github.com/OpenHFT/OpenHFT/blob/ea/docs/Java-Version-Support.adoc)
