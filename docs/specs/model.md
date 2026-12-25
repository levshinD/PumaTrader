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

- A sealed `Instrument` interface with three records: `CryptoPerpetual`, `CryptoFuture`, `CryptoOption`, with the fields from the Rust structs (id, raw symbol, currencies, `isInverse`, price and size precision and increments, multiplier, lot size, margin rates, min and max quantity, notional and price, `tsEvent`, `tsInit`; futures and options add activation and expiration; options add kind, strike price and strike currency).
- Margin rates are `Decimal`, as upstream.
- Constructors validate as the upstream `new_checked` does: precisions match increments, increments are positive, and so on. Port those checks.
- Port these operations from the `Instrument` trait: `makePrice`, `makeQty` (with the round-down option), `normalizePrice`, `normalizeQty`, `calculateNotionalValue`, `calculateBaseQuantity`.
- Notional value (`try_notional_value`): `qty × multiplier × price` for linear instruments; `qty × multiplier ÷ price` for inverse ones, unless the quote currency is requested; the result goes to `Money.fromDecimal` in the right currency (base for inverse, settlement for quanto, quote otherwise). The calculation runs in `Decimal`, so the 28-digit division matches upstream. This matters for Deribit: BTC and ETH perpetuals and futures are inverse.

## Upstream tests to port

- `core/src/nanos.rs` (139 tests), `uuid.rs` (46), `correctness.rs` (62): port all that cover behaviour kept here.
- `model/src/types/fixed.rs` (98), `price.rs` (115), `quantity.rs` (139), `money.rs` (108), `currency.rs`: port all except those for `defi`, high precision, Python, serde and Arrow.
- `model/src/identifiers/*.rs`: validation and parsing tests.
- `model/src/instruments/{mod,crypto_perpetual,crypto_future,crypto_option}.rs`: construction, validation, `make_qty`, `make_price`, notional tests.

Tests written for high precision only (16 digits) are skipped and listed in the PR, with the reason.

## Properties (jqwik)

- Parse and format round-trip for `Price`, `Quantity`, `Money` at every precision 0–9.
- `a + b − b == a` when no overflow; overflow always throws, never wraps.
- `Quantity` never goes negative through any operation.
- Ordering agrees with `Decimal` ordering of the same values.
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
