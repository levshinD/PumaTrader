# Architecture decision records

One file per decision, numbered in order. Status is Proposed, Accepted, Superseded or Rejected.
A decision changes only through a new ADR that supersedes the old one.

| ADR | Decision | Status |
| --- | --- | --- |
| [0001](0001-inbound-queue.md) | LMAX Disruptor as the inbound queue | Proposed |
| [0002](0002-fixed-point-precision.md) | Fixed-point `long` values with 9 decimals | Proposed |
| [0003](0003-event-journal.md) | Event journal storage | Proposed, choice open |
| [0004](0004-decimal-type.md) | A `Decimal` type that matches `rust_decimal` | Accepted |
| [0005](0005-ci-cd.md) | CI/CD on GitHub Actions | Accepted |
