// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.logging.LogLine;
import io.pumatrader.common.msgbus.Endpoint;
import io.pumatrader.common.msgbus.Topic;
import io.pumatrader.core.Decimal;
import io.pumatrader.core.ParamValue;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.types.Price;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;

class EventLogTest {

    private static final UUID4 ID = UUID4.parse("00000000-0000-4000-8000-000000000001");

    private final TestClock clock = new TestClock(0);
    private final EventLog log = new EventLog(clock);

    @Test
    void numbersEveryKindOfMessageWithItsTimeAndDestination() {
        log.onPublish(Topic.of("a.topic"), "one");
        clock.setTime(5);
        log.onSend(Endpoint.of("An.endpoint"), 2L);
        log.onResponse(ID, true);
        log.write(new LogLine(5, LogLevel.INFO, new TraderId("T-1"), "Comp", "hello"));

        assertThat(log.lines()).containsExactly(
                "0 0 PUBLISH a.topic \"one\"",
                "1 5 SEND An.endpoint 2",
                "2 5 RESPONSE " + ID + " true",
                "3 5 LOG Comp LogLine(timestampNs=5, level=INFO, traderId=TraderId(value=\"T-1\"), "
                        + "component=\"Comp\", message=\"hello\")");
        assertThat(new String(log.bytes(), StandardCharsets.UTF_8))
                .isEqualTo(String.join("\n", log.lines()) + "\n");
    }

    @Test
    void writesEveryRecordField() {
        assertThat(CanonicalText.of(new TimeEvent("timer", ID, 1, 2)))
                .isEqualTo("TimeEvent(name=\"timer\", eventId=" + ID + ", tsEvent=1, tsInit=2)");
        // Equal prices with different precisions are different text.
        assertThat(CanonicalText.of(Price.parse("1.0")))
                .isNotEqualTo(CanonicalText.of(Price.parse("1.00")));
    }

    @Test
    void writesEveryInstrumentField() {
        assertThat(CanonicalText.of(InstrumentStubs.btcusdInversePerp()))
                .startsWith("CryptoPerpetual(")
                .contains("marginInit=0.01", "isInverse=true", "pricePrecision=1", "tsInit=0");
    }

    @Test
    void keepsTheOrderOfCollections() {
        var map = new LinkedHashMap<String, Object>();
        map.put("b", OrderSide.BUY);
        map.put("a", null);
        assertThat(CanonicalText.of(map)).isEqualTo("{\"b\": BUY, \"a\": null}");
        assertThat(CanonicalText.of(Arrays.asList(Decimal.parse("2.50"), 1)))
                .isEqualTo("[2.50, 1]");
        assertThat(CanonicalText.of(Params.of("k", ParamValue.of(1))))
                .startsWith("{\"k\": Int(").endsWith("}");
    }

    @Test
    void keepsAMessageOnOneLine() {
        assertThat(CanonicalText.of("a\n\"b\"\\\r")).isEqualTo("\"a\\n\\\"b\\\"\\\\\\r\"");
    }

    @Test
    void refusesATypeItCannotWriteInFull() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> log.onPublish(Topic.of("a.topic"), new Object()))
                .withMessage("No canonical text for java.lang.Object");
    }
}
