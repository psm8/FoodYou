# Assumed Eating

Counts stash food as eaten without any logging, so that the diary shows the worst case until the user proves otherwise.

## Problem Statement

Food diaries fail because every meal has to be logged after it is eaten, so people forget, give up or leave things out, and the forgotten calories stay hidden.

## Solution

Food counts as eaten from the moment it is added to a stash: in one meal, or spread evenly over a use period and the meals it suits. Only what the user says lowers it: one tap for food that was not eaten, or a leftover check. After 7 days it becomes ordinary diary entries.

## User Stories

### Story: Count bought food as eaten
As a person who forgets to log meals, I want bought food counted as eaten by itself, so that nothing goes missing from my diary.
The system SHALL assign all food added to a stash to meals as assumed portions and include them in the calories of those meals and days. Assumed portions SHALL look different from food the user logged.

#### Scenario: no use period
- **WHEN** at 17:00 the user adds a 300 g salad without a use period or suited meals
- **THEN** 300 g counts in today's meal covering 17:00, marked as assumed

### Story: Spread food over a use period
As a person who buys 5 kg of rice, I want it spread over the time it lasts, so that one day does not show all of it.
The system SHALL offer one meal, 3 days, a week, a month, 3 months and a custom number of days. Each meal of the period SHALL get the amount remaining divided by the meals remaining.

#### Scenario: one meal a day
- **WHEN** the user adds 700 g of meat suited to dinner for a week
- **THEN** 100 g counts in each of the 7 dinners, today's included

#### Scenario: custom period
- **WHEN** the user enters 45 days
- **THEN** the food is spread over 45 days

### Story: Ask how long only when it matters
As a person unpacking groceries, I want few questions, so that adding food stays quick.
The system SHALL reuse the use period and suited meals last chosen for a food. For a food without them it SHALL ask how long the food lasts only when the purchase has more calories than the daily goal, or than 2000 kcal without a goal. Both SHALL be changeable for each purchase.

#### Scenario: big bag of rice
- **WHEN** the user adds 5 kg of rice for the first time
- **THEN** the app asks how long it will last

#### Scenario: bought again
- **WHEN** the user adds rice again after choosing 3 months
- **THEN** 3 months is used without asking

### Story: Keep food to its suited meals
As a person who eats pancakes only for breakfast, I want them counted there, so that my meals look right without editing.
The system SHALL assign a food only to its suited meals. On the day of purchase it SHALL use the current or next suited meal of that day, or the last one when all are over.

#### Scenario: bought in the evening
- **WHEN** at 18:00 the user adds pancakes suited to breakfast, without a use period
- **THEN** they count in today's breakfast

### Story: Choose where other food goes
As a person who snacks all day, I want food without suited meals in one place, so that I do not sort it.
The system SHALL let the user choose where food without suited meals goes: the meals by time of day, which is the default, or one all-day meal such as Snacks. When that meal is deleted or no longer lasts all day, the system SHALL use the meals by time of day again.

#### Scenario: snacks chosen
- **WHEN** Snacks is chosen and the user adds crisps without suited meals
- **THEN** the crisps count in today's Snacks

#### Scenario: chosen meal is deleted
- **WHEN** Snacks is chosen and the user deletes that meal
- **THEN** food without suited meals counts in the meals by time of day

### Story: Say that food was not eaten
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

### Story: Count logged food once
As a person who sometimes logs by hand, I want that to replace the assumption, so that nothing counts twice.
The system SHALL lower the assumed portions of a food by what diary entries take from its stash. This SHALL include the ingredients of a logged recipe.

#### Scenario: logged by hand
- **WHEN** 10 pancakes are assumed for Monday and the user logs 2 of them for Tuesday
- **THEN** Monday counts 8 and Tuesday counts 2

#### Scenario: dinner from the shopping
- **WHEN** the user logs a recipe with 200 g of pasta, and 1000 g of pasta is assumed
- **THEN** the recipe counts in full and 800 g of pasta stays assumed

### Story: Leave settled days alone
As a person looking at last month, I want it to stay as it was, so that I can trust my history.
The system SHALL turn assumed portions older than 7 days into ordinary diary entries. It SHALL NOT change or remove diary entries by itself. The user SHALL be able to edit and delete entries of any day.

#### Scenario: a week passes
- **WHEN** a salad has been assumed for a lunch 8 days ago
- **THEN** that lunch has an ordinary diary entry for it, and the salad is no longer in the stash

#### Scenario: settled day is edited
- **WHEN** the user changes an entry from 5 years ago
- **THEN** the change is saved

### Story: Change the plan of a batch
As a person whose plans changed, I want to change how long food lasts, so that the coming days are right.
The system SHALL let the user change the use period and suited meals of food in the stash, and spread what has not been counted yet over the new meals. Food without a use plan from before this feature SHALL NOT be assumed eaten until it gets one.

#### Scenario: rice lasts longer
- **WHEN** the user extends rice from one month to three
- **THEN** past days stay the same and each coming day counts less

## Implementation Decisions

- Assumed portions are calculated and kept out of the diary. See ADR-0002.
- The rules live in our own module next to the original's code. See ADR-0003.
- One function turns a batch, its use plans, last check, skips, the meals and the current time into assumed portions. It goes through the meals in order, so a skip changes only later meals.
- What is left in a batch is what has not been logged. Diary entries, recipes and corrections already lower it, so they lower the assumed portions without extra rules.
- One query gives the logged and assumed food of a day. Home, the diary and the goal use it.
- Assumed portions belong to the first profile.

Meals:

- A meal has ended when its time window is over. An all-day meal ends at midnight and comes after every other meal of its day, whatever their order in the meal plan.
- The current meal is the one whose time window contains the time of day. Between time windows it is the all-day meal, or the nearest meal when there is none.
- The all-day meal chosen for food without suited meals applies to all such food at once, as changed meal times do. When it is deleted or stops lasting all day, the time of day decides.

Use plans:

- A use plan stores its end date and not its length, so skipping never extends it. Without a use period it holds one meal.
- Changing a use plan keeps the earlier ones with the time of the change. Meals that were over by then get their share of the earlier plan again, and the new plan spreads what is left after them. So past days stay as they were without storing portions. On the day of purchase the new plan replaces the first one, because no day has passed yet.
- The last use plan is remembered for each food, and a plan change counts as a choice too. Only what the user touched is remembered, so choosing just the meals of a food does not answer how long it lasts. Deleting a food or a meal removes it from there. A plan whose suited meals are all deleted suits every meal.

Skips:

- A skip belongs to one batch, one day and one meal, and is stored as an event. It holds when the plan changes, the batch is moved or the meal gets other times, and means nothing once the meal is deleted. A portion still to come can be skipped too.
- Without a use period, skipped food goes to the other suited meals of that day that were not over when the plan started, then to the following days. After a use period it goes to the first suited meal after it that is not skipped.

Settled days:

- A day is settled when it is more than 7 calendar days before today, so a lunch 7 days ago is still assumed and one 8 days ago is logged.
- Settled days are logged when the app opens, and when the day changes while it is open. Running this twice creates no second entry.
- Each batch stores up to which day everything is logged, in the same write as the entries. The portion function gives those days nothing but still counts their meals as passed, so all later portions stay the same. The day is stored for batches without anything to log too, so that a skip undone later does not bring a settled day back.
- The entries are untracked copies, because an edited or deleted food would otherwise change them. When the user deletes one, its food goes back to the batch if that is still open, and is spread over the meals of days that are not settled.

## Testing Decisions

- The portion function is tested with plain data in the fast JVM tests, including every scenario with numbers. One test checks over many random plans, skips and checks that portions plus logged food equal what was bought.
- Skips, plan changes and the logging of settled days are tested as commands and resulting events, each also run twice.
- Tests set the clock and the time zone. Cases cover midnight, the change to summer time and a meal that runs past midnight.
- One test compares the day's total on Home, in the diary and on the goal card.
- One device test covers the whole flow: add food, skip a meal, check what is left, and see the diary, stash and goal agree.
- Scenes in `walkthroughs/` perform the visible stories in the packaged app in CI.

## Out of Scope

- Several people eating from one stash.
- Reading receipts.
- Estimating restaurant meals. They are logged by hand.

## Further Notes

Accepted limits:

- Even splits do not match what was eaten on each day. The total is right, and any entry can be changed.
- Right after shopping the day can look hopeless. The goal card shows how much is assumed, and big purchases ask how long they last.
- When the phone's clock is far ahead while settled days are logged, days that have not come yet are logged too, and correcting the clock does not take that back. Nothing counts twice, and the user can delete the entries.
- Changing meal times can move assumed portions of the last 7 days.
