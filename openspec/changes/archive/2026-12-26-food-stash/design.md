# Design

## Context

The diary, products and recipes are event-sourced, and features react to each other's events. The earlier stash changed diary code directly, subtracted only recipes, and compared amounts in the unit they were typed in.

## Implementation Decisions

- Food is held in batches that are archived at zero. See ADR-0001.
- The stash is its own feature. It reacts to diary, product and recipe events, so every way of creating an entry subtracts, including later photo logging. The diary does not know about stashes.
- The list of stashes is one aggregate and each batch is another. Everyday changes therefore never load archived batches; only removing them does.
- A batch stores the amount added as typed, what each diary entry took, and corrections, and the amount left is calculated from these. What entries took and corrections are stored as packages, servings and grams. Their weight always comes from the size the batch has now, so a new package or serving size is one event on each open batch and holds only the changed food. An entry takes as many packages as it was logged in, so an entry that does not sync with its food gives the same result. A size that is no longer known turns its packages or servings into grams.
- A batch added by weight or volume holds and gives only grams, so a new size does not change it.
- An edit that changes neither the amount, the food nor the day of a diary entry does not change what the entry took. This covers updates that only follow a food change, which arrive in any order. Turning sync on for an entry counts as a change of its food.
- A size change alone never archives a batch. If more was eaten than the new size, the batch has nothing left and is not listed, and it is back when the size is corrected again.
- What an entry took is set to an absolute value, not added to. Handling the same event twice changes nothing.
- Amounts are compared by weight, with 1 ml counted as 1 g, as recipes already do.
- The source chosen by the user (automatic, a stash, a batch or none) is stored by the stash before the diary entry is created. No choice means automatic.
- One allocation function decides which batches are used. The entry form uses it for the source and the warning before saving, and the event handler uses it to subtract.
- A correction stores the amount that is really left, and the reason unless the amount went up. For food that was eaten only a diary entry is created, with the batch as its source: the entry lowers the batch, so the difference is never subtracted twice. A day before the batch was added cannot be chosen, because such an entry would not be subtracted.
- Removing a batch is an event on that batch, used-up batches included. It keeps what entries took, so later edits of those entries take nothing from another batch instead. Deleting a stash removes its batches first and the stash last, so that after an app kill in between deleting it again finishes the work.
- An untracked copy of a food counts as the food it was copied from.
- Stash commands run one at a time, because loading, deciding and storing are separate steps.
- Batches keep a snapshot of the food for display, updated by the same product and recipe events as the diary.
- The meal for forgotten food is the one whose time window contains the current time, otherwise the nearest one.

## Testing Decisions

- Batch and stash rules, including every scenario about edits, archiving and size changes, are tested as commands and resulting events in the fast core tests.
- The allocation function is tested with plain data: priority, oldest first, dates, recipes and shortages.
- Size-change tests run both event orders.
- One integration test per flow across features (log, edit, delete, product change, product deletion). These need a device or emulator and are run before merging.

## Risks / Trade-offs

- [The app is killed after the diary entry is stored and before the stash reacts, so that entry is not subtracted] → Same limit as every feature that reacts to events here. A correction fixes it.
- [The app is killed after added foods are stored and before the list is updated, so some never appear] → Accepted; the moment is very short and the food can be added again.
- [A dish and its ingredients can both be in the stash] → Accepted; cooking for later is rare.
- [The app is killed after a food is changed and before the stash reacts, so its batches keep the old size and name] → The next change or refresh of the food repairs it.
- [While a batch has nothing left because of a wrong size, a raised entry takes too little from it and a new entry takes nothing, also after the size is corrected back] → Accepted; correcting the batch fixes it. For a raised entry, editing its amount again also does; for a new entry, picking the stash.
- [The app is killed after a food is deleted and before the stash reacts, so its batches stay] → Accepted; the user sets the amount left to zero.
- [Correcting the entry that emptied a batch does not restore it] → The form says so and offers to add the food again.
- [New stored events cannot be renamed later] → Names follow the glossary terms.
