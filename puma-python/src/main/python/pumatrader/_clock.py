# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/common/src/python/{clock,timer}.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The clock and its time events, which ``pumatrader.common`` exports."""

import datetime

from pumatrader._calls import entry
from pumatrader._java import Constant
from pumatrader._java import Value
from pumatrader._java import Wrapper
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import java_class
from pumatrader._java import to_java
from pumatrader._java import to_unsigned
from pumatrader._java import unwrap_long
from pumatrader._unsupported import unsupported
from pumatrader.core import UUID4

_JTimeEvent = java_class("io.pumatrader.core.time.TimeEvent")

_EPOCH = datetime.datetime(1970, 1, 1, tzinfo=datetime.UTC)


class TimeEvent(Value):
    """What a timer or an alert sends."""

    def __new__(cls, name, event_id, ts_event, ts_init):
        return cls.from_java(call(
            _JTimeEvent, check_type(name, str), to_java(event_id, UUID4),
            to_unsigned(ts_event, 63), to_unsigned(ts_init, 63)))

    name = Constant("name")
    event_id = Constant("eventId", UUID4.from_java)
    ts_event = Constant("tsEvent")
    ts_init = Constant("tsInit")

    def __str__(self):
        return (f"TimeEvent(name={self.name}, event_id={self.event_id}, "
                f"ts_event={self.ts_event}, ts_init={self.ts_init})")

    def __repr__(self):
        return str(self)

    def __reduce__(self):
        return TimeEvent, (self.name, self.event_id, self.ts_event, self.ts_init)


def nanos(time):
    """A time with a time zone as nanoseconds since 1970."""
    if check_type(time, datetime.datetime).tzinfo is None:
        raise TypeError("expected a datetime with non-None tzinfo")
    # A pandas Timestamp also has nanoseconds.
    value = _span(time - _EPOCH)
    if value < 0:
        raise ValueError(f"DateTime timestamp cannot be negative: {value}")
    return to_unsigned(value, 63)


def nanos_or_none(time):
    """As ``nanos``, or None for None."""
    return None if time is None else nanos(time)


def _span(delta):
    return ((delta.days * 86_400 + delta.seconds) * 1_000_000_000 + delta.microseconds * 1_000
            + getattr(delta, "nanoseconds", 0))


def _interval(delta):
    value = _span(check_type(delta, datetime.timedelta))
    if value <= 0:
        raise ValueError("Interval must be positive")
    if value >> 63:
        raise ValueError("Interval too large")
    return value


def _flag(value, default):
    return default if value is None else check_type(value, bool)


@unsupported(
    {
        "timers in a time zone": ("set_timer_zoned",),
        "clock that a strategy can control": (
            "set_time", "register_default_handler", "cancel_default_handler", "cancel_callbacks"),
    })
class Clock(Wrapper):
    """The engine's time, and a strategy's or actor's own timers.

    A timer with a callback calls it with each ``TimeEvent``. One without sends its events to
    ``on_time_event``. An error in a callback is logged and the run continues.
    """

    @classmethod
    def _of(cls, component):
        """The clock of a component's Java side."""
        clock = cls.from_java(component.engineClock())
        clock.__dict__["_component"] = component
        return clock

    def timestamp_ns(self):
        """The time in nanoseconds since 1970."""
        return self._java.timestampNs()

    def timestamp_us(self):
        """The time in whole microseconds since 1970."""
        return self._java.timestampNs() // 1_000

    def timestamp_ms(self):
        """The time in whole milliseconds since 1970."""
        return self._java.timestampNs() // 1_000_000

    def timestamp(self):
        """The time in seconds since 1970, as a float."""
        return self._java.timestamp()

    def utc_now(self):
        """The time as a ``datetime`` in UTC, to the microsecond."""
        return _EPOCH + datetime.timedelta(microseconds=self.timestamp_us())

    def timer_names(self):
        """The names of the active timers and alerts."""
        return list(self._java.timerNames())

    def timer_count(self):
        """How many timers and alerts are active."""
        return self._java.timerCount()

    def next_time_ns(self, name):
        """When a timer next fires, or None if there is no such timer."""
        return unwrap_long(self._java.nextTimeNs(check_type(name, str)))

    def set_time_alert(self, name, alert_time, callback=None, allow_past=None):
        """Sends one event at a time. A past time fires at once, unless ``allow_past`` is False."""
        self.set_time_alert_ns(name, nanos(alert_time), callback, allow_past)

    def set_time_alert_ns(self, name, alert_time_ns, callback=None, allow_past=None):
        """As ``set_time_alert``, with the time in nanoseconds since 1970."""
        call(self._java.setTimeAlertNs, check_type(name, str), to_unsigned(alert_time_ns, 63),
             self._callback(callback), _flag(allow_past, True))

    def set_timer(self, name, interval, start_time=None, stop_time=None, callback=None,
                  allow_past=None, fire_immediately=None):
        """Sends an event every ``interval``, from ``start_time`` or now, until ``stop_time``."""
        self._set_timer(
            name, _interval(interval), nanos_or_none(start_time), nanos_or_none(stop_time),
            callback, allow_past, fire_immediately)

    def set_timer_ns(self, name, interval_ns, start_time_ns=None, stop_time_ns=None,
                     callback=None, allow_past=None, fire_immediately=None):
        """As ``set_timer``, with nanoseconds."""
        self._set_timer(
            name, to_unsigned(interval_ns, 63), _time_or_none(start_time_ns),
            _time_or_none(stop_time_ns), callback, allow_past, fire_immediately)

    def _set_timer(self, name, interval, start, stop, callback, allow_past, fire_immediately):
        call(self._java.setTimerNs, check_type(name, str), interval, start or 0, stop,
             self._callback(callback), _flag(allow_past, True), _flag(fire_immediately, False))

    def cancel_timer(self, name):
        """Cancels a timer or alert. Does nothing if there is no such one."""
        self._java.cancelTimer(check_type(name, str))

    def cancel_timers(self):
        """Cancels every timer and alert."""
        self._java.cancelTimers()

    def _callback(self, callback):
        if callback is None:
            return None
        return self._component.timerCallback(entry(check_callable(callback), TimeEvent.from_java))


def check_callable(callback):
    """Returns ``callback`` if it can be called."""
    if not callable(callback):
        raise TypeError(f"'{type(callback).__name__}' object is not callable")
    return callback


def _time_or_none(value):
    return None if value is None else to_unsigned(value, 63)
