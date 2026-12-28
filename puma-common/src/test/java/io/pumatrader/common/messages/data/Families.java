// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.data;

import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** The instrument-list command families, as upstream's {@code identifier_message_tests!}. */
final class Families {

    private Families() {}

    /** Builds a command of one family. */
    @FunctionalInterface
    interface Factory<C> {
        C create(List<InstrumentId> ids, @Nullable ClientId clientId, @Nullable Venue venue,
                UUID4 commandId, long tsInit, @Nullable UUID4 correlationId,
                @Nullable Params params);
    }

    /** A family: its subscribe and unsubscribe constructors. */
    record Family(String name, Factory<SubscribeCommand> subscribe,
            Factory<UnsubscribeCommand> unsubscribe) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Family> all() {
        return Stream.of(
                new Family("quotes", SubscribeQuotes::new, UnsubscribeQuotes::new),
                new Family("trades", SubscribeTrades::new, UnsubscribeTrades::new),
                new Family("instrument", SubscribeInstrument::new, UnsubscribeInstrument::new),
                new Family("mark_prices", SubscribeMarkPrices::new, UnsubscribeMarkPrices::new),
                new Family("index_prices", SubscribeIndexPrices::new,
                        UnsubscribeIndexPrices::new),
                new Family("funding_rates", SubscribeFundingRates::new,
                        UnsubscribeFundingRates::new));
    }

    static List<InstrumentId> ids(Object command) {
        return ((InstrumentListCommand<?>) command).instrumentIds();
    }

    static Object project(Object command, InstrumentId id) {
        return ((InstrumentListCommand<?>) command).withInstrumentIds(id);
    }

    static Object project(Object command, List<InstrumentId> ids) {
        return ((InstrumentListCommand<?>) command).withInstrumentIds(ids);
    }

    /** A seeded UUID source (CLAUDE.md: every random source takes a seed). */
    static final class Uuids {
        private final SplittableRandom random;

        Uuids(long seed) {
            random = new SplittableRandom(seed);
        }

        UUID4 next() {
            return UUID4.random(random);
        }
    }
}
