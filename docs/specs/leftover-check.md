# Leftover Check

Lets a person show what food is really left, so that assumed eating is corrected with a photo or one number.

## Problem Statement

Food counts as eaten by itself, so food that is still there makes the diary too high until the app learns what is really left. Entering that for every food would be as much work as logging meals.

## Solution

The user says what is left of a food with a scale photo or one number. What is gone is logged over the meals that have passed, and the rest moves to the coming ones. Food that is not checked needs nothing.

## User Stories

### Story: Move leftovers forward
As a person with food left, I want to say how much, so that the app stops counting it as eaten.
The system SHALL log what is gone since the last check evenly over the food's suited meals that have ended since then, at most 7 days back. The rest SHALL be spread from the current suited meal, or the next one, to the end of the use period.

#### Scenario: pancakes on the third day
- **WHEN** 10 pancakes suited to breakfast are added on Monday and on Wednesday at 09:00 the user says 4 are left
- **THEN** 3 are logged for Monday's breakfast, 3 for Tuesday's, and 4 are assumed for Wednesday's

#### Scenario: no meal has ended
- **WHEN** 500 g of soup is added at 17:00 and at 18:00 the user says 300 g is left
- **THEN** 200 g is logged for the current meal and 300 g is assumed for the next one

### Story: Check several foods in a row
As a person in front of the fridge, I want to check many foods without leaving the screen, so that it takes a minute.
The system SHALL let the user check foods one after another, change them in one list, and save them together. Foods assumed eaten SHALL come first in the list. Foods not checked SHALL stay unchanged.

#### Scenario: two of five foods
- **WHEN** five foods are assumed eaten and the user checks two and saves
- **THEN** the other three still count as eaten

### Story: Check without a photo
As a person without a server or a connection, I want to check food by hand, so that the app always works.
The system SHALL accept an amount in any unit the food supports, "nothing eaten" and "all gone". This SHALL work offline and without a photo server.

#### Scenario: nothing eaten
- **WHEN** the user picks "nothing eaten" for an unopened yoghurt
- **THEN** all of it moves to the current or next suited meal

#### Scenario: all gone
- **WHEN** the user picks "all gone"
- **THEN** all of it is logged as eaten and it leaves the stash

### Story: Check with a photo
As a person at the scale, I want a photo to be enough, so that I do not search or type.
The system SHALL treat a scale photo of a food in the stash as a leftover check with the weight shown, unless the user changes it. Nothing SHALL be saved before the user confirms.

#### Scenario: food in the stash
- **WHEN** the stash has 500 g of ham and the user confirms a photo of ham showing 120 g
- **THEN** 380 g is logged as eaten and 120 g is assumed for the coming meals

#### Scenario: no photo server
- **WHEN** no photo server is set up
- **THEN** the user can still open the check by hand from the stash

### Story: Packaging weight is optional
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

### Story: Tell new food from leftovers
As a person who bought the same food again, I want to add it instead, so that it is not taken for leftovers.
The system SHALL offer "add as new" for each checked food. It SHALL preselect it for food that is not in the stash.

#### Scenario: second pack
- **WHEN** the stash has 100 g of ham and the user confirms a photo showing 300 g with "add as new"
- **THEN** the stash has 400 g of ham and nothing is logged as eaten

#### Scenario: food found later
- **WHEN** the user photographs a salad that left the stash a week ago
- **THEN** "add as new" is already selected

### Story: Check one food in several batches
As a person with two packs of the same food, I want to give one amount, so that I do not sort packs.
The system SHALL compare the amount with all batches of the food in the chosen stash and treat the oldest as eaten first.

#### Scenario: two packs
- **WHEN** a stash has 200 g of older and 300 g of newer cheese and the user says 250 g is left
- **THEN** the older batch is used up and the newer one has 250 g

### Story: Take thrown away food out
As a person who threw food away, I want it not counted as eaten, so that my calories are right.
The system SHALL let the user mark what is gone as thrown away. It SHALL then lower the assumed portions without logging anything.

#### Scenario: spoiled salad
- **WHEN** 300 g of salad is assumed for lunch and the user marks all of it as thrown away
- **THEN** lunch no longer counts it and the stash has none

## Implementation Decisions

Every check:

- What is gone is logged as diary entries with the batch as their source, one for each meal. The entries, the new last check and any correction upwards are stored so that repeating an interrupted check changes nothing twice.
- A skipped meal gets nothing of what is gone. When every ended meal was skipped, or none has ended, what is gone is logged for the current meal.
- A meal that got food from a check gets nothing more on that day, so the rest starts at the next meal to end. An all-day meal such as Snacks comes last. When the use period is already over, the rest goes to the next suited meal.
- A check starts a new spread, so earlier plans stop counting. A meal that is not over stays skipped, because the user said so on purpose.
- Assumed portions on settled days are logged where they counted, whatever is left.
- More left than expected is a correction upwards. Entries already logged stay, so the total can be too high but never too low.
- What is left is compared and stored as weight, never as servings. A cooked dish is converted to the weight of its ingredients once, when the scale is read.
- All foods checked in one list are stored in one write, also food added as new, with a batch ID fixed before saving. So a list that comes back after the app was closed can be changed and saved again without adding anything twice.
- The check by hand is exact. It opens from the stash, and from the camera before the first photo, also when the permission for the camera is refused. Home has no button of its own for it, because the photo button opens the same camera.

Meaning of a photo:

- A photo means "left", "eaten", "thrown away" or "add as new". It can be changed for each photo, and nothing is asked before the first. "Left" is preselected for food in a stash and "add as new" for other food. The preselection follows another food the user picks, until the user chooses a meaning.
- The weight is always the weight of the thing named. "Thrown away" shows what was thrown away. It lowers the oldest batches and logs nothing, and the use plan goes on, because nobody said what is left. When only that was photographed and it is within 5 g of what the stash has, all of it is taken.
- A photo checks all batches of the food in one stash: the first stash that has the food, or another one that has it when the user chooses so. New food goes to the same stash, or to the first one when no stash has the food. "Left" and "thrown away" cannot be saved for food no stash has.
- A difference under 5 g between a photo and the stash counts as nothing eaten.
- The row of a photo compares the scale with the stash by the same rule as saving: what the stash has, without what the list says was eaten from it or thrown away. It warns when there is more.

Several photos of one food:

- Photos of the same food in one list show different food. Within one stash their order does not matter. When several stashes have the food and no stash was chosen, eaten photos take it in the order of the list.
- New dishes take their ingredients first, then eaten food leaves the stash, then the rest is compared with what is left, and new food is added last:
  - Two times "left" are two packs, and their weights are added up.
  - With "left" and "eaten", the eaten photo is logged for the chosen meal and only the rest of what is gone for the past meals.
  - With "left" and "thrown away", the part thrown away is not logged.
  - With "left" and "add as new", the new food is neither compared nor logged.
  - "Eaten" never takes from food added as new in the same list. When no stash had the food, the entry is stored as not from a stash.
  - What an eaten photo takes from a batch for the current meal counts as that meal's food of that batch, so what is left of that batch goes to the next one. Another batch of the food can still be assumed for the current meal.
- An event for each photo, in the same write as the list, says that it is saved. A repeated save leaves those photos out, also when they mean something else by then, and a list that comes back shows them as saved.
- In a list with a dish and the rest of its ingredients, the dish takes its share first and the rest is compared after that, so food in the dish is not logged as eaten. When more is left than the recipe says, the dish used less. The check by hand shows what the dishes in the list leave. Confirming that amount means nothing was eaten, so it follows when a dish is removed or declined. Another amount is what is really there. Food added as new in the same list is not used for the dish.

Packaging weight:

- It is stored per food, because foods from public databases cannot be edited, and all profiles share it. It is set in the photo list or on the food's details. An empty field or zero removes it, and so does deleting the food.
- Entered in the photo list, it counts at once for every photo of that food in the list and is stored in the same write as the photos. Leaving the list forgets it. On the food's details it is stored at once.
- It is subtracted once for each photo, whatever the weight means, before a cooked dish is converted. Everything after that, the server included, uses the weight of the food alone.
- It is subtracted when the server saw packaging, unless the user switched it off, also after the user corrected the weight. The server can miss packaging, so every photo with a known food offers to enter a packaging weight. Without packaging seen, or when the photo was not read, the switch is off and the row does not claim that there is any. The choice survives another weight and a retry, but not another food.
- Packaging that weighs as much as the scale shows, or more, cannot be right. The photo cannot be saved until one of the weights is corrected or the switch is turned off.

## Testing Decisions

- Checks are tested as commands and resulting events in the fast JVM tests, each also run twice, including every scenario with numbers.
- The app is tested with no photo server set up.
- Scenes in `walkthroughs/` perform the visible stories in the packaged app in CI, with a fake photo server and a picture in front of the emulator's camera.

## Out of Scope

- Photos of a whole shelf.
- Counting the packs in one photo.

## Further Notes

Accepted limits:

- Food that was just eaten takes one more tap, because "left" is preselected.
- Without a packaging weight, packaging counts as food left and the calories are slightly too low. The row says that packaging may be included.
- When a pack was added with its packaging counted, before the packaging weight was known, the next check logs those grams as eaten, once. The amount in the stash can be corrected first.
- Several packs in one photo count as one for the packaging weight. The weight is typed without packaging then, and the switch turned off.
- Between two time windows the all-day meal is the current one. A check then leaves the rest of food without a use period in it, and not in the next meal.
