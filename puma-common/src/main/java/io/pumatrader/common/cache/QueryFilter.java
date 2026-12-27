// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------


package io.pumatrader.common.cache;

import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import org.jspecify.annotations.Nullable;

/**
 * Which orders or positions a cache query covers: any combination of venue, instrument, strategy
 * and account, where null matches every value. Upstream passes the four as optional arguments to
 * each query; one record keeps the Java signatures short.
 *
 * <p>A filter on a value the cache has never indexed matches nothing.
 *
 * @param venue the venue, or null for every venue
 * @param instrumentId the instrument, or null for every instrument
 * @param strategyId the strategy, or null for every strategy
 * @param accountId the account, or null for every account
 */
public record QueryFilter(@Nullable Venue venue, @Nullable InstrumentId instrumentId,
        @Nullable StrategyId strategyId, @Nullable AccountId accountId) {

    /** The filter that matches everything. */
    public static final QueryFilter ALL = new QueryFilter(null, null, null, null);

    /** Matches one venue. */
    public static QueryFilter venue(Venue venue) {
        return ALL.andVenue(venue);
    }

    /** Matches one instrument. */
    public static QueryFilter instrument(InstrumentId instrumentId) {
        return ALL.andInstrument(instrumentId);
    }

    /** Matches one strategy. */
    public static QueryFilter strategy(StrategyId strategyId) {
        return ALL.andStrategy(strategyId);
    }

    /** Matches one account. */
    public static QueryFilter account(AccountId accountId) {
        return ALL.andAccount(accountId);
    }

    /** This filter, also matching {@code venue}. */
    public QueryFilter andVenue(@Nullable Venue venue) {
        return new QueryFilter(venue, instrumentId, strategyId, accountId);
    }

    /** This filter, also matching {@code instrumentId}. */
    public QueryFilter andInstrument(@Nullable InstrumentId instrumentId) {
        return new QueryFilter(venue, instrumentId, strategyId, accountId);
    }

    /** This filter, also matching {@code strategyId}. */
    public QueryFilter andStrategy(@Nullable StrategyId strategyId) {
        return new QueryFilter(venue, instrumentId, strategyId, accountId);
    }

    /** This filter, also matching {@code accountId}. */
    public QueryFilter andAccount(@Nullable AccountId accountId) {
        return new QueryFilter(venue, instrumentId, strategyId, accountId);
    }
}
