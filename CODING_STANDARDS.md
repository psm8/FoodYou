- Follow the conventions of the code around you.
- Names come from `GLOSSARY.md`. A missing term gets added, or the name reconsidered.
- `core` holds domain and application logic and does not know about UI; `kcalibi` holds our own rules and uses `core` as a library (ADR-0003); `app` holds features and Compose UI, ours in the package `io.github.psm8.kcalibi`; `androidApp` is the Android shell.
- An interface needs a second implementation or a test fake for something slow or nondeterministic (HTTP, database, files, clock).
- A type two features share is a contract: its package is named for that contract.
- Every failure path is explicit. No silent catch.
- A setting that differs from the library default carries a comment saying why.
- A bug fix starts with a failing test. A test that cannot fail for a real bug is deleted.
- Comments say why, only when it is not obvious. No history words (`previously`, `now`, dates).
- A new dependency gets one line of justification in the PR.

## Event sourcing

- State changes are a command handled by a pure `Decider` (`common/Decider.kt`), which returns events. The application `*Service` wires it with `asHandler(eventStore, eventStore + eventNotifier.asEventSink())`.
- Commands for several streams that must be stored together go through `handleTogether`.
- Events are stored as JSON tagged with the class name, those of `kcalibi` with a fixed `@SerialName`, which a test pins. Never remove an event that has shipped, change its stored name, or remove, rename or retype its fields; add a new event or an optional field. A class stored under its class name can never be renamed or moved.
- Register a new event family in `DomainEventMapper` (`subclassesOfSealed`), or storing it fails at run time.
- Room tables other than the event store are read models, kept up to date by `*Synchronizer` and `*Projection` event handlers registered with `eventHandlerOf`. Never write to them from a service or a view model.
- Exception: when a service's next command decides from its own read model, the service updates it in its sink, under its lock. See `StashService`.
- A handler for one feature may listen to another feature's events; that is how features react to each other.

## Persistence

- This is Room 3: imports are `androidx.room3`, not `androidx.room`.
- A new read-model table goes into `ReadModelDatabase` in `app`, behind a database interface owned by its feature in `core` or `kcalibi` (see `FoodDiaryDatabase` and `StashDatabase`).

## Errors and warnings

- Expected failures use the repo's own `common.Result<R, E>` with `Ok(...)` and `Err(...)`, not `kotlin.Result`.
- Warnings are errors and unused return values are warnings: discard one on purpose with `val _ = ...`.

## Wiring and tests

- Dependency injection is Koin only: `factoryOf`, `viewModelOf`, `eventHandlerOf`, one `module.kt` per feature.
- Tests use `kotlin.test` with hand-written fakes; there is no mocking or assertion library.
- Deciders are tested in `commonTest` of their module by command and resulting events. Flows across features are tested in `app/src/commonTest` with `runTest { runKoin { ... } }`; these run only on a device or emulator (`scripts/gradleq :app:connectedAndroidDeviceTest`) and show as skipped everywhere else, so a green build says nothing about them.
