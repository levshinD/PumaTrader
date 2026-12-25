// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

//! Writes test vectors for PumaTrader's `Decimal` from `rust_decimal` 1.43.0, one per line:
//!
//! `op,a,b,result`
//!
//! Operands are `lo:mid:hi:negative:scale` (built with `from_parts` and then negated when
//! `negative` is 1, so a negative zero is possible). `b` is empty for unary ops, or the
//! decimal places for `round_*`. The result is the `Display` string, `OVERFLOW`, `DIVZERO`, or
//! for `cmp` one of `-1`, `0`, `1`. Output is deterministic: a fixed-seed generator.

use std::cmp::Ordering;
use std::io::{BufWriter, Write};

use rust_decimal::{Decimal, RoundingStrategy};

struct SplitMix64(u64);

impl SplitMix64 {
    fn next(&mut self) -> u64 {
        self.0 = self.0.wrapping_add(0x9E37_79B9_7F4A_7C15);
        let mut z = self.0;
        z = (z ^ (z >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
        z ^ (z >> 31)
    }

    fn below(&mut self, n: u64) -> u64 {
        self.next() % n
    }
}

#[derive(Clone, Copy)]
struct Operand {
    lo: u32,
    mid: u32,
    hi: u32,
    negative: bool,
    scale: u32,
}

impl Operand {
    fn decimal(self) -> Decimal {
        let d = Decimal::from_parts(self.lo, self.mid, self.hi, false, self.scale);
        if self.negative { -d } else { d }
    }

    fn encode(self) -> String {
        format!("{}:{}:{}:{}:{}", self.lo, self.mid, self.hi, self.negative as u8, self.scale)
    }

    fn from_u128(m: u128, negative: bool, scale: u32) -> Self {
        Operand {
            lo: m as u32,
            mid: (m >> 32) as u32,
            hi: (m >> 64) as u32,
            negative,
            scale,
        }
    }
}

const MAX96: u128 = (1u128 << 96) - 1;

fn mantissa(rng: &mut SplitMix64) -> u128 {
    match rng.below(10) {
        // Special values.
        0 => {
            let specials: [u128; 14] = [
                0, 1, 2, 5, 10, 0xFFFF_FFFF, 1 << 32, u64::MAX as u128, 1 << 64,
                MAX96, MAX96 - 1, 79_228_162_514_264_337_593_543_950_330, 5_000_000_000,
                1_000_000_000_000_000_000_000_000_000,
            ];
            specials[rng.below(specials.len() as u64) as usize]
        }
        // A power of ten times a small digit, so trailing zeros and halves appear.
        1 => {
            let digit = [1u128, 2, 3, 5, 25, 125][rng.below(6) as usize];
            let mut m = digit;
            for _ in 0..rng.below(27) {
                if m.checked_mul(10).is_some_and(|x| x <= MAX96) {
                    m *= 10;
                }
            }
            m
        }
        // Price-like and quantity-like values.
        2..=5 => (rng.next() as u128) % 1_000_000_000_000_000,
        // Any bit length up to 96.
        _ => {
            let bits = rng.below(97) as u32;
            if bits == 0 {
                0
            } else {
                let raw = ((rng.next() as u128) << 64 | rng.next() as u128) & MAX96;
                raw >> (96 - bits)
            }
        }
    }
}

fn operand(rng: &mut SplitMix64) -> Operand {
    let m = mantissa(rng);
    let scale = if rng.below(2) == 0 { rng.below(10) } else { rng.below(29) } as u32;
    let negative = rng.below(3) == 0;
    Operand::from_u128(m, negative, scale)
}

fn result(r: Option<Decimal>, div_by_zero: bool) -> String {
    match r {
        Some(d) => d.to_string(),
        None if div_by_zero => "DIVZERO".to_string(),
        None => "OVERFLOW".to_string(),
    }
}

fn main() {
    let count: usize = std::env::args().nth(1).and_then(|s| s.parse().ok()).unwrap_or(5000);
    let mut rng = SplitMix64(0x5055_4D41_5452_4144); // "PUMATRAD"
    let out = std::io::stdout();
    let mut w = BufWriter::new(out.lock());
    writeln!(w, "# rust_decimal 1.43.0 test vectors; op,a,b,result").unwrap();
    for _ in 0..count {
        let a = operand(&mut rng);
        let b = operand(&mut rng);
        let (da, db) = (a.decimal(), b.decimal());
        let (ea, eb) = (a.encode(), b.encode());
        writeln!(w, "add,{ea},{eb},{}", result(da.checked_add(db), false)).unwrap();
        writeln!(w, "sub,{ea},{eb},{}", result(da.checked_sub(db), false)).unwrap();
        writeln!(w, "mul,{ea},{eb},{}", result(da.checked_mul(db), false)).unwrap();
        writeln!(w, "div,{ea},{eb},{}", result(da.checked_div(db), db.is_zero())).unwrap();
        let order = match da.cmp(&db) {
            Ordering::Less => "-1",
            Ordering::Equal => "0",
            Ordering::Greater => "1",
        };
        writeln!(w, "cmp,{ea},{eb},{order}").unwrap();
        let dp = rng.below(29) as u32;
        for (name, strategy) in [
            ("round_even", RoundingStrategy::MidpointNearestEven),
            ("round_zero", RoundingStrategy::ToZero),
            ("round_ceil", RoundingStrategy::ToPositiveInfinity),
            ("round_floor", RoundingStrategy::ToNegativeInfinity),
        ] {
            writeln!(w, "{name},{ea},{dp},{}", da.round_dp_with_strategy(dp, strategy)).unwrap();
        }
        writeln!(w, "normalize,{ea},,{}", da.normalize()).unwrap();
        writeln!(w, "display,{ea},,{da}").unwrap();
    }
    w.flush().unwrap();
}
