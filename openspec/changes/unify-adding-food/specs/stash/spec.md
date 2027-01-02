## MODIFIED Requirements

### Requirement: Add several foods in a row
As a person unpacking groceries, I want to add many foods without leaving the screen, so that it takes little time.
The system SHALL let the user search, scan or photograph foods one after another in one list, and change or remove any of them before saving all at once. All new food of a list SHALL go to one stash, which the user can choose.

#### Scenario: shopping is saved
- **WHEN** the user scans three foods and saves
- **THEN** the chosen stash has three new batches

#### Scenario: scanned and photographed
- **WHEN** the user scans two foods, photographs a third as new food and saves
- **THEN** the chosen stash has three new batches

#### Scenario: shopping is abandoned
- **WHEN** the user leaves without saving and confirms
- **THEN** no batch is created

### Requirement: See what is left
As a person deciding what to eat, I want to see what each stash holds, so that I know what I have.
The system SHALL list the batches that have food left, per stash, with name, amount left and date added. A batch added in packages or servings SHALL be shown in that unit. Food assumed eaten SHALL stay listed. Archived batches SHALL NOT be listed.

#### Scenario: batch is used up
- **WHEN** the last of a batch is eaten
- **THEN** it disappears from the list

#### Scenario: food is assumed eaten
- **WHEN** a salad was assumed for yesterday's lunch and not checked
- **THEN** the list still shows it

### Requirement: Log forgotten food from a correction
As a person who forgot to log a meal, I want the missing amount logged as eaten, so that one correction fixes both the stash and the diary.
When the reason is "eaten", the system SHALL log the difference as in a leftover check of that batch. Only the corrected batch SHALL change.

#### Scenario: forgotten snack
- **WHEN** cheese was added at 12:30 and at 13:00 the user lowers it from 200 g to 150 g as "eaten"
- **THEN** 50 g of cheese is logged for today in the meal covering 13:00, and the batch holds 150 g
