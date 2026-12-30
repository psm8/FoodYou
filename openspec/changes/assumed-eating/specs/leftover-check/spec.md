## Purpose
Lets a person show what food is really left, so that assumed eating is corrected with a photo or one number.

## ADDED Requirements

### Requirement: Move leftovers forward
As a person with food left, I want to say how much, so that the app stops counting it as eaten.
The system SHALL log what is gone since the last check evenly over the food's suited meals that have ended since then, at most 7 days back. The rest SHALL be spread from the current suited meal, or the next one, to the end of the use period.

#### Scenario: pancakes on the third day
- **WHEN** 10 pancakes suited to breakfast are added on Monday and on Wednesday at 09:00 the user says 4 are left
- **THEN** 3 are logged for Monday's breakfast, 3 for Tuesday's, and 4 are assumed for Wednesday's

#### Scenario: no meal has ended
- **WHEN** 500 g of soup is added at 17:00 and at 18:00 the user says 300 g is left
- **THEN** 200 g is logged for the current meal and 300 g is assumed for the next one

### Requirement: Check several foods in a row
As a person in front of the fridge, I want to check many foods without leaving the screen, so that it takes a minute.
The system SHALL let the user check foods one after another, change them in one list, and save them together. Foods assumed eaten SHALL come first in the list. Foods not checked SHALL stay unchanged.

#### Scenario: two of five foods
- **WHEN** five foods are assumed eaten and the user checks two and saves
- **THEN** the other three still count as eaten

### Requirement: Check without a photo
As a person without a server or a connection, I want to check food by hand, so that the app always works.
The system SHALL accept an amount in any unit the food supports, "nothing eaten" and "all gone". This SHALL work offline and without a photo server.

#### Scenario: nothing eaten
- **WHEN** the user picks "nothing eaten" for an unopened yoghurt
- **THEN** all of it moves to the current or next suited meal

#### Scenario: all gone
- **WHEN** the user picks "all gone"
- **THEN** all of it is logged as eaten and it leaves the stash

### Requirement: Check with a photo
As a person at the scale, I want a photo to be enough, so that I do not search or type.
The system SHALL treat a scale photo of a food in the stash as a leftover check with the weight shown, unless the user changes it. Nothing SHALL be saved before the user confirms.

#### Scenario: food in the stash
- **WHEN** the stash has 500 g of ham and the user confirms a photo of ham showing 120 g
- **THEN** 380 g is logged as eaten and 120 g is assumed for the coming meals

#### Scenario: no photo server
- **WHEN** no photo server is set up
- **THEN** the user can still open the check by hand from the stash

### Requirement: Packaging weight is optional
As a person who weighs food in its pack, I want the pack's weight subtracted when it is known, so that the amount is right.
The system SHALL let the user store a packaging weight for any food and never require it. It SHALL subtract it when packaging is visible, and show this with a way to switch it off. Without one it SHALL use the weight shown and say that packaging may be included.

#### Scenario: packaging weight is known
- **WHEN** ham with a 12 g packaging weight is photographed in its pack at 82 g
- **THEN** the row shows 70 g and that 12 g was subtracted

#### Scenario: packaging weight is unknown
- **WHEN** ham without a packaging weight is photographed in its pack at 82 g
- **THEN** the row shows 82 g and says that packaging may be included

#### Scenario: food is out of its pack
- **WHEN** ham with a packaging weight is photographed on a plate
- **THEN** nothing is subtracted

### Requirement: Tell new food from leftovers
As a person who bought the same food again, I want to add it instead, so that it is not taken for leftovers.
The system SHALL offer "add as new" for each checked food. It SHALL preselect it for food that is not in the stash.

#### Scenario: second pack
- **WHEN** the stash has 100 g of ham and the user confirms a photo showing 300 g with "add as new"
- **THEN** the stash has 400 g of ham and nothing is logged as eaten

#### Scenario: food found later
- **WHEN** the user photographs a salad that left the stash a week ago
- **THEN** "add as new" is already selected

### Requirement: Check one food in several batches
As a person with two packs of the same food, I want to give one amount, so that I do not sort packs.
The system SHALL compare the amount with all batches of the food in the chosen stash and treat the oldest as eaten first.

#### Scenario: two packs
- **WHEN** a stash has 200 g of older and 300 g of newer cheese and the user says 250 g is left
- **THEN** the older batch is used up and the newer one has 250 g

### Requirement: Take thrown away food out
As a person who threw food away, I want it not counted as eaten, so that my calories are right.
The system SHALL let the user mark what is gone as thrown away. It SHALL then lower the assumed portions without logging anything.

#### Scenario: spoiled salad
- **WHEN** 300 g of salad is assumed for lunch and the user marks all of it as thrown away
- **THEN** lunch no longer counts it and the stash has none
