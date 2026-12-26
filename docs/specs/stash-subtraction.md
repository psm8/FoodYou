# Stash Subtraction

Keeps stashes up to date from the diary, so that logging food is enough and the user rarely has to correct a stash by hand.

## Problem Statement

A stash that has to be updated by hand after every meal is soon wrong, and logging the same food twice takes time nobody has.

## Solution

Every new diary entry takes its food from a stash by itself. The entry form shows the source, which can be changed or switched off, and later edits change only the batches the entry used, while they have food left.

## User Stories

### Story: Subtract logged food automatically
As a person logging a meal, I want the food taken from my stash by itself, so that I do not have to log it twice.
The system SHALL subtract every new diary entry for a food that is in a stash, without asking and in whatever unit it was logged. It SHALL use the first stash in priority order that has the food.

#### Scenario: units differ
- **WHEN** the stash holds 2 packages of 500 g and the user logs 200 g
- **THEN** 800 g is left

#### Scenario: food in two stashes
- **WHEN** "Home" and "Work" both have bread and "Home" has priority
- **THEN** the bread is taken from "Home"

#### Scenario: food is in no stash
- **WHEN** the user logs a food that no stash has
- **THEN** the entry is saved without a warning

### Story: Use the oldest batch first
As a person with two loaves of the same bread, I want the older one used first, so that the stash matches what I do.
The system SHALL take food from the oldest batch and continue with the next one in the same stash. It SHALL NOT continue into another stash.

#### Scenario: entry spans two batches
- **WHEN** a stash has batches of 100 g and 500 g and the user logs 150 g
- **THEN** the older batch is archived and the newer one holds 450 g

#### Scenario: first stash runs out
- **WHEN** "Home" has 100 g, "Work" has 300 g and the user logs 200 g
- **THEN** "Home" goes to zero and "Work" still has 300 g

### Story: Show and change the source
As a person eating at work, I want to see where the food is taken from and change it, so that the right stash goes down.
The system SHALL show the source on the entry form when a stash has the food, and let the user pick another stash or "not from stash". The choice SHALL be changeable on a saved entry.

#### Scenario: restaurant meal
- **WHEN** the user logs a food with "not from stash"
- **THEN** no stash changes

#### Scenario: source changed later
- **WHEN** the user changes a saved entry from "Home" to "Work"
- **THEN** the open batch in "Home" gets its food back and "Work" goes down

### Story: Never block the diary
As a person whose stash is slightly wrong, I want to log what I ate anyway, so that the diary stays right.
The system SHALL save the full entry when the stash has too little, set that food to zero in the stash, and warn on the form that the stash is probably wrong.

#### Scenario: not enough food
- **WHEN** the stash has 200 g and the user logs 300 g
- **THEN** a warning is shown, the diary has 300 g and the stash has none left

### Story: Follow edits while the batch has food
As a person who logged half a bread but ate a third, I want the rest back in the stash, so that a correction needs no second step.
The system SHALL give back or take the difference when an entry is edited, and give everything back when it is deleted. It SHALL change only batches the entry already used.

#### Scenario: entry is lowered
- **WHEN** an entry for 250 g is lowered to 170 g and its batch has food left
- **THEN** the batch gains 80 g

#### Scenario: entry is raised beyond what is left
- **WHEN** an entry is raised by 100 g and its batch has 60 g
- **THEN** the edit is saved, the batch goes to zero and a warning is shown

### Story: Leave used-up batches alone
As a person fixing old diary entries, I want today's stash untouched, so that history can be corrected safely.
The system SHALL NOT change an archived batch, or put its food into another batch, when an entry that used it is edited or deleted.

#### Scenario: old bread, new bread
- **WHEN** an entry for bread bought two weeks ago and used up is lowered, and a new bread was added yesterday
- **THEN** the diary changes and the new bread stays the same

#### Scenario: the entry emptied the batch
- **WHEN** an entry took the last 200 g and is then lowered to 100 g
- **THEN** the batch stays archived and the form says the food can be added again

### Story: Ignore meals from before the purchase
As a person filling in last week's diary, I want food bought since then untouched, so that late logging does not empty my stash.
The system SHALL subtract an entry only from batches added on or before the day of the entry.

#### Scenario: late entry
- **WHEN** the user logs bread for last Monday and the only batch was added yesterday
- **THEN** the batch stays the same

### Story: Subtract recipes
As a person logging a recipe, I want its ingredients or the finished dish taken from the stash, so that recipes work like other foods.
The system SHALL take a recipe from a batch of that recipe when there is one, and otherwise take each ingredient that a stash has. The same SHALL apply to recipes inside recipes. A dish that is only partly available SHALL NOT be completed from ingredients.

#### Scenario: no dish in the stash
- **WHEN** the user logs a recipe with 100 g flour and 2 g salt, and only flour is in the stash
- **THEN** 100 g of flour is subtracted and no warning is shown

#### Scenario: dish inside a recipe
- **WHEN** a logged recipe contains 200 g of a sauce recipe and the stash has 500 g of that sauce
- **THEN** 300 g of the sauce is left and its ingredients stay the same

### Story: Eat from the stash list
As a person looking at my stash, I want to log a batch directly, so that I do not have to search for the food.
The system SHALL create a diary entry from a batch with an amount and a meal, and take the food from that batch.

#### Scenario: newer batch is chosen
- **WHEN** the user eats 100 g from the newer of two batches
- **THEN** only the newer batch goes down

### Story: Count each person
As a person logging one meal for two profiles, I want both portions subtracted, so that the stash matches what was eaten.
The system SHALL subtract the logged amount once for every profile on the entry.

#### Scenario: two profiles
- **WHEN** 200 g is logged for two profiles
- **THEN** the stash goes down by 400 g

### Story: Skip entries without stash food
As a person importing old data or using quick entries, I want stashes unchanged, so that they only follow food really taken from them.
The system SHALL NOT subtract imported diary entries or quick entries.

#### Scenario: diary import
- **WHEN** the user imports the diary of an older app version
- **THEN** no stash changes

## Implementation Decisions

- Diary entries take food from batches, and used-up batches stay closed. See ADR-0001.
- The stash reacts to diary events, so every way of creating an entry subtracts.
- One allocation function decides which batches are used. The entry form uses it for the source and the warning before saving, and the event handler uses it to subtract.
- Amounts are compared by weight, with 1 ml counted as 1 g, as recipes already do.
- What an entry took is set to an absolute value, not added to. Handling the same event twice changes nothing.
- An entry takes as many packages as it was logged in, so an entry that does not sync with its food gives the same result.
- An edit that changes neither the amount, the food nor the day of a diary entry does not change what the entry took. This covers updates that only follow a food change, which arrive in any order. Turning sync on for an entry counts as a change of its food.
- The source chosen by the user (automatic, a stash, a batch or none) is stored by the stash before the diary entry is created. No choice means automatic.
- An untracked copy of a food counts as the food it was copied from.

## Testing Decisions

- The allocation function is tested with plain data: priority, oldest first, dates, recipes and shortages.
- Scenarios about edits are tested as commands and resulting events in the fast core tests.
- Logging, editing and deleting an entry have an integration test each. These need a device or emulator and are run before merging.

## Out of Scope

- Completing a partly available dish from its ingredients.
- Continuing into another stash when the first one runs out.

## Further Notes

Accepted limits:

- If the app is killed after a diary entry is stored and before the stash reacts, that entry is not subtracted. A correction fixes it.
- A dish and its ingredients can both be in the stash, because adding a dish does not subtract its ingredients.
- Correcting the entry that emptied a batch does not restore it. The form says so and offers to add the food again.
- While a batch has nothing left because of a wrong size, a raised entry takes too little from it and a new entry takes nothing, also after the size is corrected back. Correcting the batch fixes it. For a raised entry, editing its amount again also does; for a new entry, picking the stash.
