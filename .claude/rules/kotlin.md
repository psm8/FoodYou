---
paths:
  - "**/*.kt"
  - "**/*.kts"
---

# FoodYou quirks

Only what the code does not make obvious or a compiler does not catch.

## Event sourcing

- State changes are a command handled by a pure `Decider` (`common/Decider.kt`), which returns events. The application `*Service` wires it with `asHandler(eventStore, eventStore + eventNotifier.asEventSink())`.
- Events are stored as JSON tagged with the class name. Never rename, move, remove or retype an event class or field that has shipped; add a new event or an optional field.
- Register a new event family in `DomainEventMapper` (`subclassesOfSealed`), or storing it fails at run time.
- Room tables other than the event store are read models, kept up to date by `*Synchronizer` and `*Projection` event handlers registered with `eventHandlerOf`. Never write to them from a service or a view model.
- A handler for one feature may listen to another feature's events; that is how features react to each other.

## Persistence

- This is Room 3: imports are `androidx.room3`, not `androidx.room`.
- A new read-model table goes into `ReadModelDatabase` in `app`, behind a database interface owned by its feature in `core` (see `FoodDiaryDatabase`).

## Errors and warnings

- Expected failures use the repo's own `common.Result<R, E>` with `Ok(...)` and `Err(...)`, not `kotlin.Result`.
- Warnings are errors and unused return values are warnings: discard one on purpose with `val _ = ...`.

## Wiring and tests

- Dependency injection is Koin only: `factoryOf`, `viewModelOf`, `eventHandlerOf`, one `module.kt` per feature.
- Tests use `kotlin.test` with hand-written fakes; there is no mocking or assertion library.
- Deciders are tested in `core/src/commonTest` by command and resulting events. Flows across features are tested in `app/src/commonTest` with `runTest { runKoin { ... } }`; these run only on a device or emulator (`scripts/gradleq :app:connectedAndroidDeviceTest`) and show as skipped everywhere else, so a green build says nothing about them.
