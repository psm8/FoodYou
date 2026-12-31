# Stash

Keeps track of the food a person has but has not eaten yet, in one or more named places, so that it matches the real food with little effort.

## Problem Statement

Food at home and at work is easy to lose track of, and keeping a list of it by hand takes as long as logging meals. Without that list, the diary has nothing to subtract from.

## Solution

Named stashes in a priority order hold food as batches, added one or several in a row, by search or barcode, in any unit the food supports. A list and a Home card show what is left, and an amount can be corrected to match the real food, with the difference logged as eaten.

## User Stories

### Story: Several stashes in priority order
As a person who keeps food at home and at work, I want separate stashes in an order I choose, so that food is taken from the right place without asking.
The system SHALL let the user create, rename, reorder and delete stashes. The order is the stash priority. All profiles SHALL share the stashes.

#### Scenario: priority changes
- **WHEN** the user moves "Work" above "Home"
- **THEN** eaten food is looked for in "Work" first

#### Scenario: stash is deleted
- **WHEN** the user confirms deleting a stash that holds food
- **THEN** the stash and its batches are removed and diary entries stay unchanged

### Story: Stay out of the way until used
As a person who does not use a stash, I want the app to work as before, so that the feature costs me nothing.
The system SHALL show nothing about stashes on diary entries and Home until a stash exists.

#### Scenario: no stash exists
- **WHEN** the user logs a food and has no stash
- **THEN** the entry form shows no stash source and no warning

#### Scenario: first food without a stash
- **WHEN** the user adds food to the stash and none exists
- **THEN** a stash named "Home" is created and the food is added to it

### Story: Add food as a batch
As a person back from shopping, I want to add what I bought, so that it can be subtracted when I eat it.
The system SHALL add each purchase as its own batch with the date it was added, in any unit the food supports. Adding food SHALL NOT create diary entries by itself.

#### Scenario: food added in packages
- **WHEN** the user adds 2 packages of a 500 g bread
- **THEN** the stash holds a batch of 1000 g, shown as 2 packages

#### Scenario: same food bought again
- **WHEN** the user adds a food that already has a batch in the stash
- **THEN** a second batch with its own date is created

### Story: Add several foods in a row
As a person unpacking groceries, I want to add many foods without leaving the screen, so that it takes little time.
The system SHALL let the user search or scan foods one after another into the same stash, and change or remove any of them before saving all at once.

#### Scenario: shopping is saved
- **WHEN** the user scans three foods and saves
- **THEN** the chosen stash has three new batches

#### Scenario: shopping is abandoned
- **WHEN** the user leaves without saving and confirms
- **THEN** no batch is created

### Story: Add a dish
As a person who cooked more than one meal, I want to put the dish in a stash, so that I can log it later without entering it again.
The system SHALL let the user add a recipe as a batch by weight, servings or whole recipe. When a stash has its ingredients, the system SHALL offer to take them out, preselected, without logging them as eaten.

#### Scenario: dish added in servings
- **WHEN** the user adds 3 servings of a recipe with 300 g servings
- **THEN** the stash holds a 900 g batch of that recipe

#### Scenario: ingredients are taken out
- **WHEN** the user adds a whole recipe with 500 g of pasta, the stash has 1000 g, and the offer is accepted
- **THEN** the stash has the dish and 500 g of pasta, and the diary is unchanged

### Story: See what is left
As a person deciding what to eat, I want to see what each stash holds, so that I know what I have.
The system SHALL list the batches that have food left, per stash, with name, amount left and date added. A batch added in packages or servings SHALL be shown in that unit. Food assumed eaten SHALL stay listed and be marked as such. Archived batches SHALL NOT be listed.

#### Scenario: batch is used up
- **WHEN** the last of a batch is eaten
- **THEN** it disappears from the list

#### Scenario: food is assumed eaten
- **WHEN** a salad was assumed for yesterday's lunch and not checked
- **THEN** the list still shows it, marked as assumed eaten

### Story: Correct an amount
As a person whose stash does not match the fridge, I want to enter what is really left, so that the stash is right again.
The system SHALL let the user set the amount left in a batch. When the amount goes down it SHALL ask for the reason, with "eaten" selected and "thrown away" and "wrong count" as the other choices.

#### Scenario: food was thrown away
- **WHEN** the user lowers a batch from 300 g to 0 g as "thrown away"
- **THEN** the batch is archived and the diary is unchanged

#### Scenario: amount goes up
- **WHEN** the user raises the amount left
- **THEN** the new amount is saved without asking for a reason

### Story: Log forgotten food from a correction
As a person who forgot to log a meal, I want the missing amount logged as eaten, so that one correction fixes both the stash and the diary.
For food without a use plan, the system SHALL create one diary entry for the difference when the reason is "eaten", for today and the meal that fits the current time. The user SHALL be able to change the day and the meal before saving. Food with a use plan SHALL be logged as in a leftover check. Only the corrected batch SHALL change.

#### Scenario: forgotten snack
- **WHEN** at 13:00 the user lowers cheese from 200 g to 150 g as "eaten"
- **THEN** 50 g of cheese is logged for today in the meal covering 13:00, and the batch holds 150 g

### Story: Move a batch to another stash
As a person taking food to work, I want to move it between stashes, so that each stash shows what is there.
The system SHALL move a whole batch to another stash and keep its date and its links to diary entries.

#### Scenario: entry is edited after a move
- **WHEN** a batch is moved to "Work" and an entry that used it is lowered by 50 g
- **THEN** the batch in "Work" gains 50 g

### Story: Follow a corrected package size
As a person who had the wrong package size, I want the open batch to follow the fix, so that the stash is right without recounting.
The system SHALL recalculate a batch added in packages or servings when that size changes. Batches added by weight or volume, and archived batches, SHALL stay unchanged.

#### Scenario: open batch
- **WHEN** one package of bread was added, half a package was eaten, and the size changes from 500 g to 400 g
- **THEN** the batch holds 200 g

#### Scenario: used-up batches
- **WHEN** the size changes for bread eaten months ago
- **THEN** the old diary entries follow the new size and no food is added to any stash

### Story: Remove a deleted food
As a person who deletes a product or recipe, I want it gone from my stashes, so that they hold no unknown food.
The system SHALL remove the batches of a deleted food from all stashes and say so before the food is deleted.

#### Scenario: product in the stash is deleted
- **WHEN** the user deletes a product that has a batch
- **THEN** the batch is removed and no diary entry is created

### Story: Stash card on Home
As a person who opens the app to log food, I want my stash on Home, so that I reach it in one tap.
The system SHALL show a card with the stashes and the most recent batches, and let the user order it with the other Home cards. The card SHALL stay visible while a stash exists, even if it is empty.

#### Scenario: stash is empty
- **WHEN** a stash exists without food
- **THEN** the card shows an empty state with a way to add food

## Implementation Decisions

- Food is held in batches that are archived when used up. See ADR-0001.
- The stash is its own feature. It reacts to diary, product and recipe events, and the diary does not know about stashes.
- The list of stashes is one aggregate and each batch is another. Everyday changes therefore never load archived batches; only removing them does.
- A batch stores the amount added as typed, what each diary entry took, and corrections, and the amount left is calculated from these. What entries took and corrections are stored as packages, servings and grams.
- The weight of packages and servings always comes from the size the batch has now, so a new size is one event on each open batch and holds only the changed food. A size that becomes unknown turns its packages or servings into grams.
- A batch added by weight or volume holds and gives only grams, so a new size does not change it.
- A size change alone never archives a batch. If more was eaten than the new size, the batch has nothing left and is not listed, and it is back when the size is corrected again.
- A correction stores the amount that is really left, and the reason unless the amount went up. When the batch has a use plan, "eaten" and "thrown away" work like a leftover check of that batch, and "wrong count" changes only the amount and keeps the spread. Without a use plan, for food that was eaten only a diary entry is created, with the batch as its source: the entry lowers the batch, so the difference is never subtracted twice. A day before the batch was added cannot be chosen, because such an entry would not be subtracted.
- The meal for forgotten food is the one whose time window contains the current time, otherwise the nearest one.
- Every place that adds a newly cooked recipe offers to take its ingredients out: the list of foods to add, the dialog on the recipe's details, the check by hand and a photo. Adding a used-up dish again from a diary entry does not, because it is not cooked again.
- A dish takes the ingredients that a diary entry of the same recipe and amount would take: from the first stash that has the food, oldest batch first, and a recipe inside the recipe as itself when a stash has it, or else as its ingredients. An earlier batch of the same dish is not an ingredient. It takes what is there and nothing for the rest.
- The offer follows the amount and the stashes while it is open. Saving works it out again, so it never takes more than there is. When an earlier dish in the list is removed, declined or changed, a later one takes what that frees, and the list shows what each dish takes.
- The dish, what it takes and the use plans are stored in one write. The batch ID is fixed before saving, so a repeated save adds and takes nothing twice.
- A dish lowers the coming assumed portions of an ingredient and leaves the meals that were over when it was cooked. What it used is stored with the use plan for this. When it needs more than the coming meals had, the rest comes from the past ones, the latest first, because that food was in the pot and not eaten. Days already in the diary stay.
- Removing a batch is an event on that batch, used-up batches included. It keeps what entries took, so later edits of those entries take nothing from another batch instead. Deleting a stash removes its batches first and the stash last, so that after an app kill in between deleting it again finishes the work.
- Batches keep a snapshot of the food for display, updated by the same product and recipe events as the diary.
- Stash commands run one at a time, because loading, deciding and storing are separate steps.
- The names and JSON of stored stash events are permanent, so they follow the glossary terms and a test pins each one.

## Testing Decisions

- Batch and stash rules, including every scenario about archiving and size changes, are tested as commands and resulting events in the fast JVM tests.
- Size-change tests run both orders of the diary and food events.
- Flows across features (product change, product deletion) have an integration test each. These need a device or emulator and are run before merging.

## Out of Scope

- Named portions such as slices and cups.
- A separate "return leftovers" action.
- Import of stash data from FoodYou 3.

## Further Notes

Accepted limits:

- If the app is killed after added foods are stored and before the list is updated, some never appear. The food can be added again.
- If the app is killed after a photo list is stored and before the stash list is updated, its new food is missing from the stash until the photo list is opened again.
- If the app is killed after a food is changed and before the stash reacts, its batches keep the old size and name until the next change or refresh of the food.
- If the app is killed after a food is deleted and before the stash reacts, its batches stay. Setting the amount left to zero clears them.
