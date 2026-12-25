# Spec: core primitives, value types, identifiers, enums and instruments

Phase 1, steps 2 to 6. Modules: `puma-core`, `puma-model`.
Upstream: NautilusTrader `develop` @ `3bc9d273`, checked out at `~/src/nautilus_trader`.

## Scope

In scope: `UnixNanos`, `UUID4`, correctness checks, `Decimal` (ADR 0004), `Currency`, `Price`, `Quantity`, `Money`, the identifiers orders and positions need, the enums they need, and three instrument types: `CryptoPerpetual`, `CryptoFuture`, `CryptoOption`.

Out of scope: `Clock` and timers (phase 2), the `defi` feature and wei precision, high-precision mode (ADR 0002), `AccountBalance` and `MarginBalance` (phase 3), the tick schemes, order book types (phase 4), and the spread instruments (Deribit combos, deferred to phase 7). The sealed `Instrument` type must stay easy to extend with `CryptoOptionSpread` and `CryptoFuturesSpread` later.

## Rust sources

| Java | Rust |
| --- | --- |
| `io.pumatrader.core.UnixNanos` | `crates/core/src/nanos.rs` |
| `io.pumatrader.core.UUID4` | `crates/core/src/uuid.rs` |
| `io.pumatrader.core.Check` | `crates/core/src/correctness.rs` |
| `io.pumatrader.core.Decimal` | `rust_decimal` 1.43.0 (external crate, see ADR 0004) |
| `io.pumatrader.model.types.FixedPoint` | `crates/model/src/types/fixed.rs` |
| `io.pumatrader.model.types.{Price,Quantity,Money,Currency}` | `crates/model/src/types/{price,quantity,money,currency}.rs`, `crates/model/src/currencies.rs` |
| `io.pumatrader.model.identifiers.*` | `crates/model/src/identifiers/*.rs` |
| `io.pumatrader.model.enums.*` | `crates/model/src/enums.rs` |
| `io.pumatrader.model.instruments.*` | `crates/model/src/instruments/{mod,crypto_perpetual,crypto_future,crypto_option}.rs` |

## Behaviour

### Core primitives

- `UnixNanos` is a plain `long` of nanoseconds since the Unix epoch, with static helpers (no wrapper object on hot paths). Port the parsing and formatting helpers from `nanos.rs` that events and reports use (RFC 3339 output, millis and micros conversions). Upstream is `u64`; Java `long` covers dates up to the year 2262, which is enough.
- `UUID4` is a validated version-4 UUID, a record over two `long`s, with the canonical lowercase string form. Generation takes an explicit random source, so backtests can seed it (CLAUDE.md determinism rules).
- `Check` holds the correctness checks: `validString` (non-empty, not all whitespace, ASCII only, same order of checks as `check_valid_string_ascii`), `predicateTrue`/`False`, `inRange` for `long`, `positive`, `nonNegative`, and string contains. A failed check throws `IllegalArgumentException` with a message that names the parameter, as upstream does.

### Fixed-point values

- Raw scale is 10^9 (`FIXED_PRECISION = 9`), stored in a `long`. A value with precision `p` must have a raw value that is a multiple of 10^(9 − p); constructors from raw values reject extra digits rather than round them.
- `Price` and `Money` are signed. Range is ±9,223,372,036 (`PRICE_MAX`, `MONEY_MAX` in standard precision).
- `Quantity` is unsigned upstream (`u64`, max 18,446,744,073). Java stores a signed `long`, so the Java maximum is 9,223,372,036, half the upstream range. This is enough for Deribit contract counts and sizes. Every operation checks the result stays at or above zero.
- Sentinels: `Price.UNDEF` (raw `Price.RAW_UNDEF` = `Long.MAX_VALUE`, precision 0), the error raw value `Price.RAW_ERROR` (`Long.MIN_VALUE`, sorts below every price) and `Quantity.UNDEF`. Sentinels survive negation, and checked arithmetic on them returns null. Sentinels print like any raw value at their precision (`Price.UNDEF` prints `9223372036`), as upstream.
- Equality and ordering compare raw values only, so `Price.parse("1.0")` equals `Price.parse("1.00")` (standard-precision behaviour). Hash codes must agree with that, so hash the raw value, not the precision.
- Addition and subtraction give the larger precision of the two operands. Plain `add`/`subtract` may pass the value range, as upstream allows for intermediates, and throw `ArithmeticException` only on `long` overflow (or, for `Quantity`, a negative result). `checkedAdd`/`checkedSubtract` return null for sentinels and for results outside the range. `Money` arithmetic throws `IllegalArgumentException` on a currency mismatch.
- `Quantity × Quantity` uses the split multiply-divide from `checked_mul_div_raw`, so it cannot overflow in the middle, and gives the larger precision. The result can hold finer raw digits than its declared precision; that is upstream behaviour and must be kept.
- Parsing from strings follows `FromStr`: underscores are ignored, the precision is the number of fractional digits, and scientific notation is accepted. Formatting prints exactly `precision` fractional digits.
- Converting from a `double` (only at the edges) rounds `value × 10^p` half away from zero, then scales up, as `f64_to_fixed_i64` does. Converting from a `Decimal` uses banker's rounding (`bankers_round`). Keep both rules, because upstream uses both.
- `correctRaw` rounds raw values half away from zero to a valid multiple, falling back towards zero on overflow (`correct_raw_i64`).
- No `double` or `BigDecimal` in engine arithmetic (CLAUDE.md). `Decimal` (ADR 0004) is the only non-fixed-point number type.

### Currency

- A record: code, precision, ISO 4217 number, name, `CurrencyType`. Equality and hashing use the code only, as upstream.
- The registry starts with all 91 built-in currencies of `currencies.rs`, in `Currencies` (generated from that file; regenerate it when the upstream pin moves). Upstream deliberately gives USDC and USDT 8 decimals, not their on-chain 6. `Currency` has constants for USD, EUR, BTC, ETH, SOL, USDT and USDC; others are found with `fromCode`.
- New currencies can be registered at startup (Deribit's instrument list can introduce more). `getOrCreateCrypto` creates an unknown code with precision 8, as upstream.

### Identifiers

- Records over a `String`, validated in the compact constructor as upstream's `new_checked`. `toString` is the value; equality and hashing use the value; ordering is by code point, which is Rust's UTF-8 byte order.
- ASCII (`Check.validStringAscii`): `TraderId`, `StrategyId`, `AccountId`, `Venue`, `ClientOrderId`, `VenueOrderId`, `ClientId`, `OrderListId`, `ComponentId`, `ExecAlgorithmId`. Any non-blank text (`Check.validStringUtf8`): `Symbol`, `PositionId`.
- `TraderId` and `StrategyId` must contain `-` with a non-empty name and tag around the **last** `-`; `StrategyId` also accepts `EXTERNAL`. `AccountId` (`<issuer>-<number>`) splits on the **first** `-`.
- `TradeId` follows upstream's 36-byte `StackStr`: non-empty, at most 36 bytes, ASCII, no NUL, not all ASCII whitespace, checked in that order with upstream's messages.
- `InstrumentId` is a `Symbol` and a `Venue`, with string form `SYMBOL.VENUE`, ordered by symbol then venue. Parsing splits on the **last** `.`, so symbols may contain dots; the venue is validated first. Leave the option-series parsing and `parse_parent_components` for later.
- Deribit option symbols such as `BTC-27DEC24-100000-C` must parse as plain symbols.

### Enums

Port only what orders, positions and instruments need: `OrderSide`, `OrderType`, `OrderStatus`, `TimeInForce`, `TriggerType`, `LiquiditySide`, `PositionSide`, `OmsType`, `AccountType`, `ContingencyType`, `CurrencyType`, `AssetClass`, `InstrumentClass`, `OptionKind`.

- Keep the upstream order of the constants and their numeric values (`value()`, `fromValue`), because some upstream code compares them and events carry them. `EnumsTest` pins both, and the names, against the oracle.
- `toString` is upstream's string form (the constant name, `SCREAMING_SNAKE_CASE`); `parse` ignores ASCII case only, as `strum`'s `ascii_case_insensitive`.
- There is no `NO_ORDER_SIDE` constant: upstream v2 uses `Option<OrderSide>`, so a missing side is a null `OrderSide`. Where upstream serializes a missing value as a token (`NO_ORDER_SIDE`, `NO_POSITION_SIDE`, `NO_CONTINGENCY`, `NO_TRIGGER`), the enum has `NONE_TOKEN`, `format(@Nullable)` and `parseOptional`.

### Instruments

- A sealed `Instrument` interface permitting three final classes: `CryptoPerpetual`, `CryptoFuture`, `CryptoOption`. Combos are added to the `permits` list later.
- Fields as the Rust structs: id, raw symbol, currencies, `isInverse`, price and size precision and increments, multiplier, lot size, margin rates, min and max quantity, notional and price, `tsEvent`, `tsInit`. Futures and options add the underlying currency, activation and expiration. Options add kind, strike price, strike currency, and the optional underlying instrument ID, premium style, exercise style and settlement type (new enums `OptionPremiumStyle`, `ExerciseStyle`, `SettlementType`).
- Instances are built with a builder, as upstream's `bon` builder: about 25 terms, nine optional. Multiplier and lot size default to 1, margin rates to 0. `toBuilder()` derives a changed copy. An unset required term throws `IllegalStateException`.
- Equality and hash use the instrument ID and the type only, as upstream.
- Fixed per type: asset class `CRYPTOCURRENCY`; instrument class `SWAP`, `FUTURE`, `OPTION`; the base currency is the perpetual's base or the future's and option's underlying.
- Construction checks exactly what upstream's `new_checked` checks, in its order and with its messages: price and size precision equal their increments' precision; then the price increment, the strike (options), the size increment, the multiplier and the lot size are positive. Upstream's constructors do not call `validate_instrument_common`; it is ported as the static `Instrument.validateCommon`, as upstream only its tests call it.
- Trait defaults ported as default methods: `costCurrency` (base when inverse, settlement when quanto, quote otherwise), `isQuanto` (USD and the USD stablecoins BUSD, FDUSD, pUSD, TUSD, USDC, USDC.e, USDP, USDT count as one currency), `hasExpiration`, `allowsNegativePrice` (not when inverse valuation divides by price), `minPriceIncrementPrecision`, `minSizeIncrementPrecision`.
- `makePrice` rounds half to even to the increment's precision without trailing zeros, at the instrument's price precision; it does not snap to the increment grid, as upstream. `makeQty` does the same, or rounds towards zero with `roundDown`, and throws "value rounded to zero for quantity" if a positive value rounds to zero. The `double` overloads go through the double's shortest text (`Check.f64`, Rust's `Display`) and `Decimal`, as upstream.
- `normalizePrice` and `normalizeQty` restate a value at the instrument's precision, keeping the raw value, and reject sentinels, values needing rounding, and values off the increment grid, with upstream's messages.
- `calculateNotionalValue` (`try_notional_value`): with `useQuoteForInverse` on an inverse instrument, the quantity itself in the quote currency; inverse and not premium-based, `qty × multiplier ÷ price` (positive price required); otherwise `qty × multiplier × price`. Options are premium-based, so an inverse option's premium is multiplied and counted in the base currency. The result is in the cost currency, through `Money.fromDecimal`. The calculation runs in `Decimal`, so the 28-digit division matches upstream. This matters for Deribit: BTC and ETH perpetuals and futures are inverse.
- `calculateBaseQuantity`: `qty ÷ lastPrice` rounded half to even to the size increment's precision.
- Tick navigation on the fixed price increment: `nextBidPrice(s)` and `nextAskPrice(s)` from a `double` (floor or ceil of `value ÷ increment`, then `n` steps), and `nextPrice(side, Decimal, n)` (`next_price_from_decimal`, on the raw grid after rounding the value to 9 decimals in the step's direction). Both return empty for a negative `n`, an unrepresentable value, or a price outside the min and max price.

## Upstream tests to port

- `core/src/nanos.rs` (139 tests), `uuid.rs` (46), `correctness.rs` (62): port all that cover behaviour kept here.
- `model/src/types/fixed.rs` (98), `price.rs` (115), `quantity.rs` (139), `money.rs` (108), `currency.rs`: port all except those for `defi`, high precision, Python, serde and Arrow.
- `model/src/identifiers/*.rs`: validation and parsing tests.
- `model/src/instruments/{mod,crypto_perpetual,crypto_future,crypto_option}.rs`: construction, validation, `make_qty`, `make_price`, normalize, notional, base quantity and tick navigation tests. The `mod.rs` tests written on spot currency pairs run on linear perpetuals with the same grid, limits and margins.

Tests written for high precision only (16 digits) are skipped and listed in the PR, with the reason.

## Properties (jqwik)

- Parse and format round-trip for `Price`, `Quantity`, `Money` at every precision 0–9.
- `a + b − b == a` when no overflow; overflow always throws, never wraps.
- `Quantity` never goes negative through any operation.
- Ordering agrees with `Decimal` ordering of the same values.
- Made prices and quantities normalize unchanged; linear and inverse notional match `BigDecimal`; tick steps land on the grid on the correct side of the value.
- `Decimal` matches vectors generated by real `rust_decimal` 1.43.0 (`oracle/decimal-vectors`), and agrees with `BigDecimal` where results are exact (test code only, ADR 0004).

## Deliberate differences from NautilusTrader

- `Quantity` maximum is 9,223,372,036, not 18,446,744,073. Upstream tests that use the `u64` range are scaled to this range (for example, the intermediate-overflow multiply uses 4e9 × (2 + 1e-9) instead of 9e9 × (2 + 1e-9)).
- Upstream's `ERROR_PRICE` (raw 0, precision 255) is an FFI marker and is not ported; precision 255 is not a valid Java `Price`. The raw sentinel `PRICE_ERROR` is ported as `Price.RAW_ERROR`.
- Upstream has a panicking and a checked constructor for most values (`new` and `new_checked`, `from_raw` and `from_raw_checked`). Java has one method that throws `IllegalArgumentException` with the checked variant's message, without upstream's `Condition failed: ` panic prefix.
- `Quantity.saturatingSubtract` and `Currency.getOrCreateCryptoWithContext` do not log yet; upstream logs a warning. Logging comes with `puma-common`.
- `Money` has no operators with `Decimal` or `double` operands (upstream's `Money + Decimal` gives a `Decimal`). Use `asDecimal()` instead.
- `Decimal.parse` is strict and rejects inputs with more digits than fit, where `rust_decimal`'s `from_str` rounds them. Value-type parsing does not go through `Decimal.parse`, so it is not affected.
- Upstream tests for the `defi` feature, high precision, Python, serde, Arrow, FFI and memory layout are not ported.
- Identifiers are plain records over `String`, not interned (`Ustr`) values; equality compares the text.
- Not ported yet: `Venue.from_code` and its venue map (CME and other MIC codes), `TradeId::from_bytes` (Arrow and FFI), `ActorId`, option-series and futures identifiers.
- `AccountId.issuer()` validates the issuer as a `Venue`; upstream skips that check, so an issuer of only whitespace, which upstream accepts, throws here.
- No high-precision mode, no `defi` feature.
- `Option<T>` fields become `@Nullable` fields inside the model and `Optional` in public accessors (CLAUDE.md).
- Instruments are final classes with a builder, not records (CLAUDE.md's porting table): a record would expose its 25-argument constructor and could not keep optional terms as `@Nullable` fields behind `Optional` accessors.
- Not ported on instruments: tick schemes (the `tick_scheme` field, named schemes and their tests; stepping uses the fixed increment), the free-form `info` parameters, `isin`, `exchange` and `strategy_type` (always empty on crypto instruments), and the non-crypto instrument types, including upstream's `CurrencyPair` test fixtures.
- Upstream's paired `try_x` and `x` instrument methods are one method that throws: `IllegalArgumentException` where `try_x` returns an error, `ArithmeticException` on decimal overflow. Tick navigation returns `Optional`.
- `makePrice` and `makeQty` from a `double` refuse a double whose shortest text has more than 28 decimals, where `rust_decimal` rounds it (strict `Decimal.parse`, above). Only magnitudes below about 1e-12 with many significant digits are affected.
- `normalizePrice` does not check that raw scales match: every precision here is at most 9, so they always do (the mismatch needs `defi` wei values).
