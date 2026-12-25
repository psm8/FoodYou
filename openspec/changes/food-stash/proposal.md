# Proposal

## Why

Logging every meal by hand takes over an hour a day. A stash that subtracts what is eaten by itself makes logging faster and gives later photo logging something to subtract from.

## What Changes

- Several named stashes (such as home and work) in a priority order.
- Food is added as batches, one or several in a row, by search or barcode, in any unit the food supports.
- Logging a food that is in a stash subtracts it without asking. The entry shows the source, which can be changed or switched off.
- Editing or deleting an entry changes only the batches it used, and only while they have food left.
- Correcting an amount to match the real food can log the difference as eaten.
- A stash list, eating directly from it, moving batches between stashes, and a Home card.

Not included: named portions such as slices and cups, photo recognition and its server, a "cooked this recipe" action, a separate "return leftovers" action, and import of stash data from the earlier app.

## Capabilities

### New Capabilities
- `stash`: stashes, the batches in them, corrections and the Home card
- `stash-subtraction`: how diary entries take food from stashes and give it back

### Modified Capabilities

None.

## Impact

- New stash feature in the domain and app modules, new stored events and new read-model tables.
- The screens for adding and editing diary entries, Home and its card order, and navigation.
- Built new on `main`. Branch `feat/food-stash`, PR #31 and issues #1 to #60 are the reference. Issue #60 is covered by this change.
