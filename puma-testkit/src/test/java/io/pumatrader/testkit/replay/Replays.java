// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.instruments.InstrumentStubs;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The session of {@link DeterminismReplayTest}, which can also run in a JVM of its own. */
final class Replays {

    static final int QUOTES = 400;

    private Replays() {}

    static EventLog run(long seed, boolean queuedCallbacks) {
        List<Instrument> instruments = List.of(InstrumentStubs.linearBtcusdt(),
                InstrumentStubs.btcusdInversePerp(), InstrumentStubs.linearEthusdt());
        List<InstrumentId> ids = instruments.stream().map(Instrument::id).toList();
        return ReplaySession.run(seed, queuedCallbacks, QUOTES, instruments,
                List.of(new MakerStrategy(ids), new BracketStrategy(ids)));
    }

    /** Writes the log of one run. Arguments: the seed, whether callbacks queue, and the file. */
    public static void main(String[] args) throws IOException {
        Files.write(Path.of(args[2]),
                run(Long.parseLong(args[0]), Boolean.parseBoolean(args[1])).bytes());
    }
}
