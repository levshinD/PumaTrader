// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.component.Component;
import io.pumatrader.common.component.ComponentRegistry;
import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.core.time.TimeEventHandler;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalLong;
import java.util.SplittableRandom;

/**
 * A scripted session: it loads instruments, starts the components, moves the clock through a
 * random walk of quotes, and stops the components, with a {@link StubVenue} answering their
 * orders. Everything random comes from the seed, so the {@link EventLog} of two runs with the same
 * settings and components is the same.
 *
 * <p>Components are passed in because this module cannot see {@code puma-trading}. Each gets a
 * clock of its own, as an actor is its clock's default timer handler. Use new ones for each run.
 */
public final class ReplaySession {

    /** 2026-01-01T00:00:00Z. */
    private static final long START_NS = 1_767_225_600_000_000_000L;
    private static final long SECOND_NS = 1_000_000_000L;
    private static final int STOP_TIMEOUT_SECONDS = 300;

    private final int quotes;
    private final List<Instrument> instruments;
    private final List<Component> components;
    private final SplittableRandom random;
    private final TestClock clock;
    private final EventLog log;
    private final Cache cache = new Cache();
    private final MessageBus bus;
    private final ComponentRegistry registry = new ComponentRegistry();
    private final StubVenue venue;
    private final List<TestClock> clocks = new ArrayList<>();
    /** Each instrument's mid price, in price increments. */
    private final long[] mids;

    private ReplaySession(long seed, boolean queuedCallbacks, int quotes,
            List<Instrument> instruments, List<? extends Component> components) {
        this.quotes = quotes;
        this.instruments = List.copyOf(instruments);
        this.components = List.copyOf(components);
        this.random = new SplittableRandom(seed);
        this.clock = clock();
        this.log = new EventLog(clock);
        var trader = new TraderId("TRADER-001");
        this.bus = new MessageBus(trader, UUID4.random(random));
        bus.setTap(log);
        bus.callbacks().setQueued(queuedCallbacks);
        this.venue = new StubVenue(clock, cache, bus, random.split());
        this.mids = random.longs(instruments.size(), 15_000, 25_000).toArray();
        UuidSource uuids = UuidSource.seeded(random.nextLong());
        for (Component component : this.components) {
            TestClock own = clock();
            clocks.add(own);
            component.register(trader, own, cache, bus, uuids, log);
            registry.register(component);
        }
    }

    /**
     * Runs a session to its end and returns its log.
     *
     * @param seed decides the quotes, the venue's answers and every ID
     * @param queuedCallbacks whether handlers run from the callback queue, as in the runtimes
     * @param quotes how many quotes to publish
     * @param instruments the instruments to load and quote
     * @param components the unregistered actors and strategies to run
     * @throws IllegalStateException if a component does not stop
     */
    public static EventLog run(long seed, boolean queuedCallbacks, int quotes,
            List<Instrument> instruments, List<? extends Component> components) {
        return new ReplaySession(seed, queuedCallbacks, quotes, instruments, components).run();
    }

    private TestClock clock() {
        var created = new TestClock(random.nextLong());
        created.setTime(START_NS);
        return created;
    }

    private EventLog run() {
        instruments.forEach(cache::addInstrument);
        for (Component component : components) {
            registry.start(component.componentId());
            settle();
        }
        for (Instrument instrument : instruments) {
            bus.publishInstrument(bus.switchboard().instrumentTopic(instrument.id()), instrument);
            settle();
        }
        for (int i = 0; i < quotes; i++) {
            advanceTo(clock.timestampNs() + random.nextLong(1, 2 * SECOND_NS));
            quote(random.nextInt(instruments.size()));
        }
        stop();
        return log;
    }

    private void quote(int index) {
        Instrument instrument = instruments.get(index);
        mids[index] += random.nextLong(-10, 11);
        long spread = random.nextLong(1, 4);
        long now = clock.timestampNs();
        var quote = new QuoteTick(instrument.id(), price(instrument, mids[index] - spread),
                price(instrument, mids[index] + spread), size(instrument), size(instrument), now,
                now);
        cache.addQuote(quote);
        venue.onQuote(quote);
        bus.publishQuote(bus.switchboard().quotesTopic(instrument.id()), quote);
        settle();
    }

    private static Price price(Instrument instrument, long increments) {
        return Price.fromRaw(instrument.priceIncrement().raw() * increments,
                instrument.pricePrecision());
    }

    private Quantity size(Instrument instrument) {
        return Quantity.fromRaw(instrument.sizeIncrement().raw() * random.nextLong(1, 1_000),
                instrument.sizePrecision());
    }

    /** Moves every clock to {@code ns}, running the timers on the way in time order. */
    private void advanceTo(long ns) {
        OptionalLong next = nextEventTime();
        while (next.isPresent() && next.getAsLong() <= ns) {
            long time = Math.max(next.getAsLong(), clock.timestampNs());
            clock.setTime(time);
            List<TimeEventHandler> due = new ArrayList<>();
            clocks.forEach(own -> due.addAll(own.matchHandlers(own.advanceTime(time))));
            Collections.sort(due);
            for (TimeEventHandler handler : due) {
                bus.dispatchTimeEvent(handler);
                settle();
            }
            next = nextEventTime();
        }
        clock.setTime(ns);
        clocks.forEach(own -> own.advanceTime(ns));
    }

    private OptionalLong nextEventTime() {
        return clocks.stream().map(TestClock::nextEventTimeNs).filter(OptionalLong::isPresent)
                .mapToLong(OptionalLong::getAsLong).min();
    }

    /** Runs the waiting callbacks and commands until there are none. */
    private void settle() {
        do {
            while (bus.callbacks().drain(Integer.MAX_VALUE)) { }
        } while (venue.processNext());
    }

    private void stop() {
        for (Component component : components) {
            registry.stop(component.componentId());
            settle();
        }
        for (int i = 0; i < STOP_TIMEOUT_SECONDS; i++) {
            if (components.stream().allMatch(c -> c.state() == ComponentState.STOPPED)) {
                return;
            }
            advanceTo(clock.timestampNs() + SECOND_NS);
        }
        throw new IllegalStateException("Components still running: " + components);
    }
}
