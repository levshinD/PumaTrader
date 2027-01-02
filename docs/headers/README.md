# Source file headers

Every Java and Python file starts with one of these headers. `./gradlew check` runs `checkHeaders` and fails on a missing or wrong one.

- `ported-file.txt`: for files ported from NautilusTrader. Replace `<crate>/src/<path>` with the real Rust path at the pinned commit. A Python type stub names the upstream `.pyi` file instead.
- `new-file.txt`: for files with no upstream source.
