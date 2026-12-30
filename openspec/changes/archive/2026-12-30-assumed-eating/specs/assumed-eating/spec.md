## Purpose
Counts stash food as eaten without any logging, so that the diary shows the worst case until the user proves otherwise.

## ADDED Requirements

### Requirement: Count bought food as eaten
As a person who forgets to log meals, I want bought food counted as eaten by itself, so that nothing goes missing from my diary.
The system SHALL assign all food added to a stash to meals as assumed portions and include them in the calories of those meals and days. Assumed portions SHALL look different from food the user logged.

#### Scenario: no use period
- **WHEN** at 17:00 the user adds a 300 g salad without a use period or suited meals
- **THEN** 300 g counts in today's meal covering 17:00, marked as assumed

### Requirement: Spread food over a use period
As a person who buys 5 kg of rice, I want it spread over the time it lasts, so that one day does not show all of it.
The system SHALL offer one meal, 3 days, a week, a month, 3 months and a custom number of days. Each meal of the period SHALL get the amount remaining divided by the meals remaining.

#### Scenario: one meal a day
- **WHEN** the user adds 700 g of meat suited to dinner for a week
- **THEN** 100 g counts in each of the 7 dinners, today's included

#### Scenario: custom period
- **WHEN** the user enters 45 days
- **THEN** the food is spread over 45 days

### Requirement: Ask how long only when it matters
As a person unpacking groceries, I want few questions, so that adding food stays quick.
The system SHALL reuse the use period and suited meals last chosen for a food. For a food without them it SHALL ask how long the food lasts only when the purchase has more calories than the daily goal, or than 2000 kcal without a goal. Both SHALL be changeable for each purchase.

#### Scenario: big bag of rice
- **WHEN** the user adds 5 kg of rice for the first time
- **THEN** the app asks how long it will last

#### Scenario: bought again
- **WHEN** the user adds rice again after choosing 3 months
- **THEN** 3 months is used without asking

### Requirement: Keep food to its suited meals
As a person who eats pancakes only for breakfast, I want them counted there, so that my meals look right without editing.
The system SHALL assign a food only to its suited meals. On the day of purchase it SHALL use the current or next suited meal of that day, or the last one when all are over.

#### Scenario: bought in the evening
- **WHEN** at 18:00 the user adds pancakes suited to breakfast, without a use period
- **THEN** they count in today's breakfast

### Requirement: Choose where other food goes
As a person who snacks all day, I want food without suited meals in one place, so that I do not sort it.
The system SHALL let the user choose where food without suited meals goes: the meals by time of day, which is the default, or one all-day meal such as Snacks. When that meal is deleted or no longer lasts all day, the system SHALL use the meals by time of day again.

#### Scenario: snacks chosen
- **WHEN** Snacks is chosen and the user adds crisps without suited meals
- **THEN** the crisps count in today's Snacks

#### Scenario: chosen meal is deleted
- **WHEN** Snacks is chosen and the user deletes that meal
- **THEN** food without suited meals counts in the meals by time of day

### Requirement: Say that food was not eaten
As a person who skipped the meat today, I want to say so in one tap, so that today is right without a photo.
The system SHALL let the user skip one assumed portion or all of them in a meal. Skipped food SHALL be spread over the later meals of its use period, whose end stays the same. When none is left, it SHALL move to the next suited meal.

#### Scenario: fewer days left
- **WHEN** 700 g of meat lasts 7 dinners and the first 3 are skipped
- **THEN** each of the last 4 dinners counts 175 g

#### Scenario: single meal
- **WHEN** the user skips a salad assumed for lunch without a use period
- **THEN** it counts in the next meal

#### Scenario: skipped by mistake
- **WHEN** the user undoes the skip
- **THEN** the portions are as they were before

### Requirement: Count logged food once
As a person who sometimes logs by hand, I want that to replace the assumption, so that nothing counts twice.
The system SHALL lower the assumed portions of a food by what diary entries take from its stash. This SHALL include the ingredients of a logged recipe.

#### Scenario: logged by hand
- **WHEN** 10 pancakes are assumed for Monday and the user logs 2 of them for Tuesday
- **THEN** Monday counts 8 and Tuesday counts 2

#### Scenario: dinner from the shopping
- **WHEN** the user logs a recipe with 200 g of pasta, and 1000 g of pasta is assumed
- **THEN** the recipe counts in full and 800 g of pasta stays assumed

### Requirement: Leave settled days alone
As a person looking at last month, I want it to stay as it was, so that I can trust my history.
The system SHALL turn assumed portions older than 7 days into ordinary diary entries. It SHALL NOT change or remove diary entries by itself. The user SHALL be able to edit and delete entries of any day.

#### Scenario: a week passes
- **WHEN** a salad has been assumed for a lunch 8 days ago
- **THEN** that lunch has an ordinary diary entry for it, and the salad is no longer in the stash

#### Scenario: settled day is edited
- **WHEN** the user changes an entry from 5 years ago
- **THEN** the change is saved

### Requirement: Change the plan of a batch
As a person whose plans changed, I want to change how long food lasts, so that the coming days are right.
The system SHALL let the user change the use period and suited meals of food in the stash, and spread what has not been counted yet over the new meals. Food without a use plan from before this feature SHALL NOT be assumed eaten until it gets one.

#### Scenario: rice lasts longer
- **WHEN** the user extends rice from one month to three
- **THEN** past days stay the same and each coming day counts less
