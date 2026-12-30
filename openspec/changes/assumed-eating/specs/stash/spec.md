## MODIFIED Requirements

### Requirement: Add food as a batch
As a person back from shopping, I want to add what I bought, so that it can be subtracted when I eat it.
The system SHALL add each purchase as its own batch with the date it was added, in any unit the food supports. Adding food SHALL NOT create diary entries by itself.

#### Scenario: food added in packages
- **WHEN** the user adds 2 packages of a 500 g bread
- **THEN** the stash holds a batch of 1000 g, shown as 2 packages

#### Scenario: same food bought again
- **WHEN** the user adds a food that already has a batch in the stash
- **THEN** a second batch with its own date is created

### Requirement: Add a dish
As a person who cooked more than one meal, I want to put the dish in a stash, so that I can log it later without entering it again.
The system SHALL let the user add a recipe as a batch by weight, servings or whole recipe. When a stash has its ingredients, the system SHALL offer to take them out, preselected, without logging them as eaten.

#### Scenario: dish added in servings
- **WHEN** the user adds 3 servings of a recipe with 300 g servings
- **THEN** the stash holds a 900 g batch of that recipe

#### Scenario: ingredients are taken out
- **WHEN** the user adds a whole recipe with 500 g of pasta, the stash has 1000 g, and the offer is accepted
- **THEN** the stash has the dish and 500 g of pasta, and the diary is unchanged

### Requirement: See what is left
As a person deciding what to eat, I want to see what each stash holds, so that I know what I have.
The system SHALL list the batches that have food left, per stash, with name, amount left and date added. A batch added in packages or servings SHALL be shown in that unit. Food assumed eaten SHALL stay listed and be marked as such. Archived batches SHALL NOT be listed.

#### Scenario: batch is used up
- **WHEN** the last of a batch is eaten
- **THEN** it disappears from the list

#### Scenario: food is assumed eaten
- **WHEN** a salad was assumed for yesterday's lunch and not checked
- **THEN** the list still shows it, marked as assumed eaten

### Requirement: Log forgotten food from a correction
As a person who forgot to log a meal, I want the missing amount logged as eaten, so that one correction fixes both the stash and the diary.
For food without a use plan, the system SHALL create one diary entry for the difference when the reason is "eaten", for today and the meal that fits the current time. The user SHALL be able to change the day and the meal before saving. Food with a use plan SHALL be logged as in a leftover check. Only the corrected batch SHALL change.

#### Scenario: forgotten snack
- **WHEN** at 13:00 the user lowers cheese from 200 g to 150 g as "eaten"
- **THEN** 50 g of cheese is logged for today in the meal covering 13:00, and the batch holds 150 g
