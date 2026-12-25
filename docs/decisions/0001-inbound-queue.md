# 0001. LMAX Disruptor as the inbound queue

- Status: Proposed
- Date: 2026-12-24

## Context

One engine thread owns all trading state (CLAUDE.md). Adapters run network I/O on virtual threads and must hand venue events to that thread. The hand-off has many producers and one consumer, must keep arrival order per producer, and should not allocate per message on the hot path. NautilusTrader does the same with Tokio tasks sending into the core through channels.

## Options

1. **LMAX Disruptor 4.x** (`MultiProducerSequencer`, one `EventHandler`): preallocated ring of mutable events, so no allocation per message; batching on the consumer side; mature, widely known in Java trading.
2. **Agrona `ManyToOneConcurrentArrayQueue`**: lower-level and lighter, but it queues object references, so each message is still an allocation unless pooled by hand.
3. **`java.util.concurrent` queues**: simple, but allocate per node or per message and give no batching.

## Decision

Use the Disruptor. Events in the ring are flyweights that the engine thread copies into immutable domain events (or reads in place on the hot paths). In backtest there is no queue: the data iterator calls the engine directly.

## Consequences

- Ring size and wait strategy are config; start with a power-of-two size and `BlockingWaitStrategy` for live, and measure busy-spin against it in JMH.
- A full ring blocks producers. Adapters must treat that as back-pressure and log it, never drop events silently.
- The Disruptor is a dependency of `puma-live` only, so the core modules stay free of it.
