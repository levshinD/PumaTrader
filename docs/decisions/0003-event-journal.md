# 0003. Event journal storage

- Status: Proposed, choice open (needed by phase 6)
- Date: 2026-12-24

## Context

The journal is the durable record of state-changing messages. The cache is rebuilt from it on restart, and services outside the core read from it. Records are encoded with Simple Binary Encoding (SBE). It must append on the engine thread without blocking for long, and replay in order on start.

## Options

1. **Chronicle Queue**: memory-mapped, append-only, with tailers for other processes, so the services can read it directly. Open-source edition is Apache-2.0; replication and some enterprise features are commercial. Relies on JDK internals, so check Java 25 support first.
2. **Custom memory-mapped log**: a small segment file format (length-prefixed SBE records, CRC, roll by size) on `FileChannel` or `MemorySegment`. Full control and no JDK-internals risk, but you write and test recovery, tailing and segment rolling yourself.
3. **Aeron Archive**: records Aeron streams to disk; a good fit if Aeron already carries the service feeds, but heavier to run.

## Decision

Not yet made. Prototype options 1 and 2 at the start of phase 6 with a JMH append benchmark and a kill-and-replay test, then accept one here.

## Consequences

- Until then the journal stays behind an interface in `puma-persistence`, so the choice does not leak into the engines.
