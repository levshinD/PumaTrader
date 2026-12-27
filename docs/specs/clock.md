# Spec: clock and timers

Phase 2, step 3. Module: `puma-core`, package `io.pumatrader.core.time`.
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`.

`kernel.md` (step 3) sets the scope. This spec records the behaviour read from the Rust source and the Java design.

## Rust sources

| Java | Rust |
| --- | --- |
| `Clock` | `crates/common/src/clock/mod.rs` (`Clock` trait, validation helpers) |
| `CallbackRegistry` | `clock/mod.rs` (`CallbackRegistry`) |
| `TestClock` | `clock/virtual.rs` (`VirtualClock`) |
| `TimeEvent`, `TimeEventCallback`, `TimeEventHandler`, `TestTimer` | `crates/common/src/timer.rs` (`VirtualTimer`, `TimerInterval::Fixed`) |
| `LiveClock`, `LiveTimer` | `crates/common/src/live/clock.rs`, `live/timer.rs` (timer arithmetic only) |
| `MonotonicTime` | `crates/core/src/time.rs` (`AtomicTime`) |

## Behaviour

### Time

- `Clock.timestampNs()`, `timestampUs()`, `timestampMs()` (truncating), and `timestamp()` (seconds as a `double`, display and the Python boundary only).
- `TestClock` time moves only through `setTime(ns)` and `advanceTime(toNs, setTime)`. Advancing backwards throws ("Invariant: time must be non-decreasing, …").
- `LiveClock` reads wall time from an injected `WallTime` source (the system one calls `Instant.now()`). It is the only class allowed to, which `DeterminismTest` already enforces by name. Like `AtomicTime`'s real-time mode, each read returns `max(now, last + 1)`, so live time is strictly increasing even when the system clock steps back.

### Alerts and timers (both clocks)

- `setTimeAlertNs(name, alertTimeNs, callback, allowPast)`. `allowPast` defaults to true. A past alert time moves to now and fires at once. With `allowPast` false it is refused: "Timer '{name}' alert time {rfc3339} was in the past (current time is {now})".
- `setTimerNs(name, intervalNs, startTimeNs, stopTimeNs, callback, allowPast, fireImmediately)`:
  - The interval must be positive.
  - A start time of 0 or none means now.
  - The first event is at the start time if `fireImmediately` is set, and one interval later otherwise.
  - With `allowPast` false, a first event in the past is refused, and so is a stop time at or before now.
  - The stop time must be after the start time.
  - The stop time is inclusive: an event exactly at it fires, and the timer then expires.
  - Error messages follow upstream word for word.
- The name must be non-empty and valid (`check_valid_string_utf8`, already in `Check`).
- The call needs a callback, unless a default handler or a callback already registered under that name exists ("No callbacks provided").
- Validation runs before anything changes, so a refused call leaves the existing timer in place. A valid call with an existing name cancels and replaces that timer.
- `timerNames()` (sorted, as upstream's `BTreeMap`), `timerCount()`, `timerExists(name)` and `nextTimeNs(name)` see only unexpired timers.
- `cancelTimer(name)`, `cancelTimers()`, and `reset()`, which also clears the named callbacks and, for `TestClock`, sets time back to 0.

### Firing (`TestClock`)

- `advanceTime` pops the due events from a queue ordered by `(tsEvent, name)`, advancing each timer and re-queuing its next event. A queue entry whose timer was cancelled or replaced is skipped. The events come back sorted by `tsEvent`, then name, and each fires once, even when time is advanced to the same point again.
- `matchHandlers(events)` pairs each event with its callback: the named one, or else the default handler. It throws if there is neither ("Event '{name}' should have associated handler").
- The queue compacts when it holds more than twice as many entries as there are live timers.

### Callbacks

- `TimeEventCallback` is a functional interface `(TimeEvent) -> void`.
- The registry wraps each registered callback in a revocation scope, as upstream's shared `AtomicBool`. `cancelDefaultHandler` revokes the default scope, and `cancelCallbacks`/`reset` revoke the named scope. A handler already matched but not yet run then does nothing. Callbacks registered later get a new scope and run.
- All of this happens on the engine thread, so the scope is a plain flag, not an atomic.

### `TimeEvent`

- A record `(String name, UUID4 eventId, long tsEvent, long tsInit)`.
- Display: `TimeEvent(name={name}, event_id={id}, ts_event={ts}, ts_init={ts})`.
- `TimeEventHandler` orders by `tsEvent`, name, `tsInit`, then event ID string (`cmp_time_events`).

### Event IDs (determinism)

Upstream draws `UUID4::new()` (random) for every event. Here, each clock takes a seed and draws event IDs from its own `EventIds` (a seeded `SplittableRandom`) with `UUID4.random`. `TestClock` has to be built with an explicit seed. `LiveClock` uses a seeded generator too, with the seed taken from configuration, so its IDs never come from an unseeded source. Upstream also draws an ID for every queue entry. The Java queue keys entries by `(tsEvent, name)` and draws IDs only for emitted events, so the same session always gives the same IDs. IDs cannot match NautilusTrader, which draws them at random, so parity compares everything except the event ID.

### `LiveClock` timers

- The `LiveTimer` arithmetic is ported:
  - **Start normalization:** a next time at or before now moves to now, floored to the microsecond, unless it is the stop boundary.
  - **Past-due adjustment.**
  - **Stop bound:** inclusive. The timer expires after the terminal event.
  - **Start delay:** `max(next − now, 0)`.
  - **Fire immediately.**
- Firing goes through two interfaces:
  - `TimerScheduler.schedule(delayNs, task)`. The production implementation uses a `ScheduledExecutorService`, and the tests use a manual scheduler.
  - `TimeEventSender.send(TimeEventHandler)`: the event with the timer's callback, resolved when the timer was set. Phase 5 plugs the Disruptor in here.
- A timer task never runs a callback itself. It only sends the event, and the engine thread runs the handler.
- `cancel` and replacement retire the task, so a late scheduler tick sends nothing (upstream's task retirement tests).
- `LiveClock` takes its sender in the constructor and requires it, so upstream's senderless-start panic cannot happen.
- Time comes from `MonotonicTime`, a port of `AtomicTime`'s real-time mode: `max(wall, last + 1)` by compare-and-set, so it strictly increases. The system clock is read only in `LiveClock.systemWallTime()`, and the ArchUnit determinism rule exempts that class alone. All system `LiveClock`s share one `MonotonicTime`, as upstream shares one `AtomicTime`.

## Java shape

- `Clock` is an interface.
- `TestClock` and `LiveClock` are final classes, owned by the engine thread and not thread-safe. The only exception is `LiveClock`'s time read, which is safe from any thread, as upstream's `AtomicTime`.
- Optional parameters (`startTimeNs`, `stopTimeNs`, `callback`, `allowPast`, `fireImmediately`) use overloads plus one full method, with `@Nullable` for the absent values and `0` for "start now". The `Instant` and `Duration` overloads (`setTimeAlert`, `setTimer`) are upstream's datetime default methods. (The draft's `TimerSpec` builder was dropped: the overloads cover every call site, as upstream's `Option` arguments do.)
- `TimeEvent` is a record; `TimeEventHandler` pairs it with its callback and orders by upstream's `cmp_time_events` (ts_event, name, ts_init, event ID).
- Expected validation failures throw `IllegalArgumentException` with upstream's message. Upstream returns `anyhow::Result` for these, and they are programming errors at the call site. Invariant violations (time going backwards, a missing handler) throw `IllegalStateException`.

## Upstream tests to port

- `clock/tests.rs`: 77 tests. 59 are ported (`TestClockTest`, and the two callback revocation tests in `CallbackRegistryTest`). The four `*_default_impl` tests and the three conversion tests run against the `Instant` and `Duration` overloads. `clock_reset_revokes_queued_named_callbacks_only` is gated on the Python feature upstream, but its behaviour is generic, so it is ported. 18 are skipped:

| Skipped | Reason |
| --- | --- |
| `set_timer_zoned_*` (5), `timer_schedule_*` (5) | zoned and deadline schedules (phase 8) |
| `clock_api_*` (7) | `ClockApi` is a `RefCell` wrapper for Python and Rust borrow checks; there is no Java equivalent |
| `python_callback_revocation_survives_reregistration` | Python callbacks (step 8) |

- `timer.rs`: 18 tests and 3 properties. 13 tests are ported (`TestTimerTest`) and all 3 properties (`ClockPropertiesTest`; `test_timer_with_operations` is the body of `prop_timer_advance_operations`). Skipped: the calendar test (phase 8) and the two Python callback tests (step 8).
  - `time_event_handler_run_dispatches_tap_before_callback` waits for the message bus tap (step 4). It is ported there, and noted in that step's spec.
- `live/timer.rs` (25): ported in `LiveTimerTest` on a manual scheduler: stop bound, past-due adjustment (the fixed cases; the scheduled cases wait for phase 8), start normalization, start delay, the three retirement tests, fire immediately, expiry after the terminal event, restart while active, and cancel keeping a queued callback. Skipped: the tokio and DST runtime tests, the Rust-local callback tests (owner thread, leases, registered tokens: Java callbacks need none), the senderless tests (a sender is required), and the calendar and schedule tests (phase 8).
- `live/clock.rs` (8): ported in `LiveClockTest`: queued callback revocation, replacement cancelling the previous task, alert callback persistence, reset, `timerExists` after expiry, and a failed alert keeping the existing timer. The races upstream forces with a pausing sender are covered by the retirement tests. Skipped: the global sender test and the deadline schedule test. `LiveClockTest` also runs `ExecutorTimerScheduler` on a real thread.

### Deviations

- Timestamps are signed, so the largest interval is `Long.MAX_VALUE` nanoseconds; a larger `Duration` fails with "Interval exceeds i64 nanoseconds" (upstream: u64).
- Upstream logs a warning when a timer is replaced or an alert time is adjusted. Logging arrives in step 6; the warnings are added then.
- Upstream's `VirtualTimer` keeps an occurrence index for deadline schedules; it is left out until phase 8.

## Properties (jqwik)

- Upstream's three: for any timer and any sequence of advances and cancels, `TestTimer` emits exactly the model's series (none repeats, none past the stop time); advancing in one batch or step by step gives the same events; a terminal event near `Long.MAX_VALUE` fires once and expires with no following time.
- Cancelling or replacing at any point emits nothing more under the old timer.
- The same seed and the same calls give identical event lists, event IDs included.

## Oracle

There is no clock oracle. The 2.0.0rc11 wheel's Python `Clock.new_test()` can set the time, but it has no `advance_time` and fires no timers, so a script cannot replay timer sequences through it. The ported upstream tests pin the behaviour. Timer firing inside a whole session is compared with NautilusTrader by the phase 4 backtest parity harness.
