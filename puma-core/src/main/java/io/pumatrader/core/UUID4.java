// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/core/src/uuid.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import java.util.HexFormat;
import java.util.random.RandomGenerator;

/**
 * A version 4, RFC 4122 variant UUID, used as the id of every event. Stored as two {@code long}s;
 * the string form is lowercase and hyphenated.
 *
 * <p>Generation takes an explicit random source, so backtests can seed it (CLAUDE.md determinism
 * rules). Upstream generates from the operating system's random source.
 */
public record UUID4(long mostSignificantBits, long leastSignificantBits) {

    private static final long VERSION_MASK = 0xF000L;
    private static final long VERSION_4 = 0x4000L;
    private static final long VARIANT_MASK = 0xC000_0000_0000_0000L;
    private static final long VARIANT_RFC4122 = 0x8000_0000_0000_0000L;

    /**
     * Validates the version and variant bits.
     *
     * @throws IllegalArgumentException if the bits are not a version 4, RFC 4122 UUID
     */
    public UUID4 {
        if ((mostSignificantBits & VERSION_MASK) != VERSION_4) {
            throw new IllegalArgumentException("UUID is not version 4");
        }
        if ((leastSignificantBits & VARIANT_MASK) != VARIANT_RFC4122) {
            throw new IllegalArgumentException("UUID is not RFC 4122 variant");
        }
    }

    /** A new random UUID4 drawn from {@code random}, with the version and variant bits set. */
    public static UUID4 random(RandomGenerator random) {
        long msb = (random.nextLong() & ~VERSION_MASK) | VERSION_4;
        long lsb = (random.nextLong() & ~VARIANT_MASK) | VARIANT_RFC4122;
        return new UUID4(msb, lsb);
    }

    /**
     * Parses a UUID in hyphenated ({@code 2d89666b-1a1e-4a75-b193-4eb3b454c757}) or simple
     * (32 hex digits) form, in either case.
     *
     * @throws IllegalArgumentException if the string is malformed or not a version 4 UUID
     */
    public static UUID4 parse(String value) {
        String hex;
        if (value.length() == 36) {
            for (int position : new int[] {8, 13, 18, 23}) {
                if (value.charAt(position) != '-') {
                    throw new IllegalArgumentException("invalid UUID string: '" + value + "'");
                }
            }
            hex = value.substring(0, 8) + value.substring(9, 13) + value.substring(14, 18)
                    + value.substring(19, 23) + value.substring(24);
        } else if (value.length() == 32) {
            hex = value;
        } else {
            throw new IllegalArgumentException("invalid UUID length: '" + value + "'");
        }
        for (int i = 0; i < hex.length(); i++) {
            if (Character.digit(hex.charAt(i), 16) < 0) {
                throw new IllegalArgumentException("invalid UUID string: '" + value + "'");
            }
        }
        return new UUID4(
                HexFormat.fromHexDigitsToLong(hex, 0, 16), HexFormat.fromHexDigitsToLong(hex, 16, 32));
    }

    @Override
    public String toString() {
        HexFormat hex = HexFormat.of();
        String a = hex.toHexDigits(mostSignificantBits);
        String b = hex.toHexDigits(leastSignificantBits);
        return a.substring(0, 8) + '-' + a.substring(8, 12) + '-' + a.substring(12, 16) + '-'
                + b.substring(0, 4) + '-' + b.substring(4, 16);
    }
}
