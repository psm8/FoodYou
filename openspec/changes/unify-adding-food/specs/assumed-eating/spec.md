## MODIFIED Requirements

### Requirement: Change the plan of a batch
As a person whose plans changed, I want to change how long food lasts, so that the coming days are right.
The system SHALL let the user change the use period and suited meals of food in the stash, and spread what has not been counted yet over the new meals.

#### Scenario: rice lasts longer
- **WHEN** the user extends rice from one month to three
- **THEN** past days stay the same and each coming day counts less

## ADDED Requirements

### Requirement: Assume all stash food eaten
As a person looking at my stash, I want all of it to count the same way, so that I do not wonder which food does.
The system SHALL give every batch a use plan. Food found without one SHALL get it when the app starts, counted from that day, with the use period and suited meals last chosen for the food, or else a week.

#### Scenario: old bag of rice
- **WHEN** the stash holds 700 g of rice without a use plan and no use period was ever chosen for rice
- **THEN** after the app starts 100 g is assumed for each of 7 days, today included, and no earlier day changes

#### Scenario: use period is remembered
- **WHEN** old rice has no use plan and 3 months was last chosen for rice
- **THEN** it is spread over 3 months from today

#### Scenario: app is started again
- **WHEN** the app starts a second time
- **THEN** the use plans stay as they are
