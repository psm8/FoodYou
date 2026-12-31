# Daily Goal

Shows on Home how the day stands against a calorie goal, and puts the next step one tap away.

## Problem Statement

A list of meals does not say how the day stands. Whoever wants to stay under a number of calories has to add them up, and assumed food makes that harder to see.

## Solution

Two Home cards: one shows the day's calories, logged and assumed, against a daily goal, and one shows the current meal, where food that was not eaten can be skipped.

## User Stories

### Story: Set a daily goal
As a person losing weight, I want a calorie goal for each day, so that I know what to stay under.
The system SHALL let the user set, change and remove one daily calorie goal. Past days SHALL keep the goal they had.

#### Scenario: goal is changed
- **WHEN** the user lowers the goal from 2200 to 2000 kcal today
- **THEN** today shows 2000 and yesterday still shows 2200

### Story: Goal card on Home
As a person opening the app, I want to see the day against my goal, so that I know where I stand.
The system SHALL show the day's calories, logged and assumed together, next to the goal, and how much of them is assumed. Without a goal it SHALL show the calories and a way to set one.

#### Scenario: over the goal because of assumed food
- **WHEN** the goal is 2000 kcal, 1200 is logged and 1300 is assumed
- **THEN** the card shows 2500 of 2000 kcal, with 1300 assumed

### Story: Current meal on Home
As a person who just went shopping, I want to see the current meal, so that I know where the food was counted.
The system SHALL show the current meal with its logged and assumed food, and let the user skip one assumed food or all of them there.

#### Scenario: nothing eaten for lunch
- **WHEN** the current meal is lunch with two assumed foods and the user taps "Didn't eat any"
- **THEN** lunch shows neither, and both move to later meals

### Story: Order the new cards
As a person who arranged Home, I want the new cards to fit in, so that I keep control of it.
The system SHALL let the user order the new cards with the existing ones. The default order SHALL be goal, current meal, stash, calendar and meals. An order chosen earlier SHALL be kept, with the new cards after it.

#### Scenario: order was changed before
- **WHEN** the user had moved the meals to the top before the update
- **THEN** the meals stay on top and the new cards follow the old ones

## Implementation Decisions

- The goal is stored with the day it starts on, so past days keep theirs.
- The current meal card always shows today and follows the clock, whatever day is selected on Home. It cannot add food, because Home adds food to the selected day.
- The cards join the existing order setting. The default order applies only to users who never changed it.

## Testing Decisions

- The goal of each day and the numbers on the card are tested with plain data in the fast JVM tests.
- Scenes in `walkthroughs/` perform the visible stories in the packaged app in CI.

## Out of Scope

- Challenges and badges.

## Further Notes

Accepted limits:

- A goal set while the phone's clock is days behind applies from that wrong date on, so the later past days get it too. Only the goal shown for those days changes, not their food.
