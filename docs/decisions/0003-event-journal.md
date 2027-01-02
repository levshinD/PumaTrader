# 0003. Event journal storage

- Status: Proposed, Chronicle Queue preferred (2026-12-28); accept or reject it by phase 6
- Date: 2026-12-24

## Context

The journal is the durable record of state-changing messages. The cache is rebuilt from it on restart, and services outside the core read from it. Records are encoded with Simple Binary Encoding (SBE). It must append on the engine thread without blocking for long, and replay in order on start.

## Options

1. **Chronicle Queue**: memory-mapped, append-only, with tailers for other processes, so the services can read it directly. Open-source edition is Apache-2.0; replication and some enterprise features are commercial. Relies on JDK internals. Java 25 is [supported](https://github.com/OpenHFT/OpenHFT/blob/ea/docs/Java-Version-Support.adoc) from `chronicle-bom` 2026.20 (checked 2026-12-28), with several `--add-opens` and `--add-exports` flags.
2. **Custom memory-mapped log**: a small segment file format (length-prefixed SBE records, CRC, roll by size) on `FileChannel` or `MemorySegment`. Full control and no JDK-internals risk, but you write and test recovery, tailing and segment rolling yourself.
3. **Aeron Archive**: records Aeron streams to disk; a good fit if Aeron already carries the service feeds, but heavier to run.

## Decision

Chronicle Queue is preferred, but not accepted yet. It would be both the journal and the feed to the services around the core, so no message broker such as Kafka is needed ([services](../design/services.md)).

Prototype options 1 and 2 at the start of phase 6 with a JMH append benchmark and a kill-and-replay test, then accept one here. If Chronicle Queue fails either test, reconsider option 2, which would also need its own way for services to read the journal.

## Consequences

- Until then the journal stays behind an interface in `puma-persistence`, so the choice does not leak into the engines.
- With Chronicle Queue, services that read the journal run on the same machine as the core. The open-source edition [cannot share a queue between machines](https://github.com/OpenHFT/Chronicle-Queue/blob/ea/README.adoc) or use a network drive; that needs the paid replication feature or a forwarder of our own.
- With Chronicle Queue, old files stay until we delete them, so we need a cleanup job that waits for every reader, and a disk space alert.
