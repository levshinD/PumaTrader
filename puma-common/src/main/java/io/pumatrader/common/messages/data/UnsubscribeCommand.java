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

import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** A release of a subscription ({@code UnsubscribeCommand}). */
public sealed interface UnsubscribeCommand extends DataCommand
        permits UnsubscribeInstrument, UnsubscribeInstruments, UnsubscribeQuotes,
                UnsubscribeTrades, UnsubscribeBars, UnsubscribeMarkPrices, UnsubscribeIndexPrices,
                UnsubscribeFundingRates {

    /** The command ID. */
    UUID4 commandId();

    /** The ID of a related message, if any. */
    @Nullable UUID4 correlationId();

    /** Returns this release with another command ID; everything else is kept. */
    default UnsubscribeCommand withCommandId(UUID4 commandId) {
        return switch (this) {
            case UnsubscribeInstrument c -> new UnsubscribeInstrument(c.instrumentIds(),
                    c.clientId(), c.venue(), commandId, c.tsInit(), c.correlationId(), c.params());
            case UnsubscribeInstruments c -> new UnsubscribeInstruments(c.clientId(), c.venue(),
                    commandId, c.tsInit(), c.correlationId(), c.params());
            case UnsubscribeQuotes c -> new UnsubscribeQuotes(c.instrumentIds(), c.clientId(),
                    c.venue(), commandId, c.tsInit(), c.correlationId(), c.params());
            case UnsubscribeTrades c -> new UnsubscribeTrades(c.instrumentIds(), c.clientId(),
                    c.venue(), commandId, c.tsInit(), c.correlationId(), c.params());
            case UnsubscribeBars c -> new UnsubscribeBars(c.barTypes(), c.clientId(), c.venue(),
                    commandId, c.tsInit(), c.correlationId(), c.params());
            case UnsubscribeMarkPrices c -> new UnsubscribeMarkPrices(c.instrumentIds(),
                    c.clientId(), c.venue(), commandId, c.tsInit(), c.correlationId(), c.params());
            case UnsubscribeIndexPrices c -> new UnsubscribeIndexPrices(c.instrumentIds(),
                    c.clientId(), c.venue(), commandId, c.tsInit(), c.correlationId(), c.params());
            case UnsubscribeFundingRates c -> new UnsubscribeFundingRates(c.instrumentIds(),
                    c.clientId(), c.venue(), commandId, c.tsInit(), c.correlationId(), c.params());
        };
    }

    /**
     * Merges releases of the same subscription ({@code UnsubscribeCommand::group}).
     *
     * <p>Two list commands merge when they are the same type and share the command ID, {@code
     * tsInit}, correlation ID, client, venue and params. A group takes the position of its first
     * command, and its members keep their input order, deduplicated. Commands without a member
     * list are never merged. The input is not changed.
     */
    static List<UnsubscribeCommand> group(List<? extends UnsubscribeCommand> commands) {
        var heads = new ArrayList<UnsubscribeCommand>();
        var members = new ArrayList<@Nullable List<Object>>();
        for (UnsubscribeCommand command : commands) {
            List<?> own = switch (command) {
                case InstrumentListCommand<?> c -> c.instrumentIds();
                case BarTypeListCommand<?> c -> c.barTypes();
                default -> null;
            };
            if (own == null) {
                heads.add(command);
                members.add(null);
                continue;
            }
            int found = -1;
            for (int i = 0; i < heads.size(); i++) {
                if (members.get(i) != null && sameRelease(heads.get(i), command)) {
                    found = i;
                    break;
                }
            }
            if (found >= 0) {
                Objects.requireNonNull(members.get(found)).addAll(own);
            } else {
                heads.add(command);
                members.add(new ArrayList<>(own));
            }
        }
        var grouped = new ArrayList<UnsubscribeCommand>(heads.size());
        for (int i = 0; i < heads.size(); i++) {
            grouped.add(withMembers(heads.get(i), members.get(i)));
        }
        return List.copyOf(grouped);
    }

    private static boolean sameRelease(UnsubscribeCommand a, UnsubscribeCommand b) {
        return a.getClass() == b.getClass()
                && a.commandId().equals(b.commandId())
                && a.tsInit() == b.tsInit()
                && Objects.equals(a.correlationId(), b.correlationId())
                && Objects.equals(a.clientId(), b.clientId())
                && Objects.equals(a.venue(), b.venue())
                && Objects.equals(a.params(), b.params());
    }

    @SuppressWarnings("unchecked")
    private static UnsubscribeCommand withMembers(UnsubscribeCommand head,
            @Nullable List<Object> members) {
        if (members == null) {
            return head;
        }
        return switch (head) {
            case InstrumentListCommand<?> c ->
                    (UnsubscribeCommand) c.withInstrumentIds(
                            (List<InstrumentId>) (List<?>) members);
            case BarTypeListCommand<?> c ->
                    (UnsubscribeCommand) c.withBarTypes((List<BarType>) (List<?>) members);
            default -> head;
        };
    }
}
