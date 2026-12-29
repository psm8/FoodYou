# Design

## Context

The stash already stores purchases as batches, and diary entries take food from them. A meal has a time window or lasts all day, and new installations already have an all-day Snacks meal. The original app has Home cards that can be ordered, but no calorie goal.

## Implementation Decisions

- Assumed portions are calculated and kept out of the diary. See ADR-0002
- The rules live in our own module next to the original's code. See ADR-0003
- One function turns a batch, its use plan, last check, skips, the meals and the current time into assumed portions. It goes through the meals in order, so a skip changes only later meals.
- What is left in a batch is what has not been logged. Diary entries, recipes and corrections already lower it, so they lower the assumed portions without extra rules.
- A use plan stores its end date and not its length, so skipping never extends it. Without a use period it holds one meal, and a skip moves it to the next suited one.
- A skip belongs to one batch, one day and one meal, and is stored as an event. It holds when the plan changes, the batch is moved or the meal gets other times, and means nothing once the meal is deleted. A portion still to come can be skipped too. Without a use period, skipped food goes to the other suited meals of that day that were not over when the plan started, then to the following days. After a use period it goes to the first suited meal after it that is not skipped.
- Changing a use plan keeps the earlier ones with the time of the change. Meals that were over by then get their share of the earlier plan again, and the new plan spreads what is left after them. So past days stay as they were without storing portions. On the day of purchase the new plan replaces the first one, because no day has passed yet.
- A check logs what is gone as diary entries with the batch as their source, one for each meal. The entries, the new last check and any correction upwards are stored so that repeating an interrupted check changes nothing twice.
- A skipped meal gets nothing of what is gone. When every ended meal was skipped, or none has ended, what is gone is logged for the current meal and the rest goes to the next one. When the use period is already over, the rest goes to the next suited meal.
- A check starts a new spread, so earlier plans no longer count. A meal that is not over stays skipped, because the user said so on purpose. The meals that already got food from a check on that day get nothing more. Assumed portions older than 7 days are logged where they counted, whatever is left.
- All foods checked in one list are stored in one write. Each food added as new follows in a write of its own, with a batch ID fixed before saving. So a list that comes back after the app was closed can be changed and saved again without adding anything twice.
- In the correction dialog, "eaten" and "thrown away" work like a check of that batch when it has a use plan. "Wrong count" changes only the amount and keeps the spread.
- More left than expected is a correction upwards. Entries already logged stay, so the total can be too high but never too low.
- When the app opens, and when the day changes while it is open, portions older than 7 days are logged as entries. Running this twice creates no second entry.
- A day is settled when it is more than 7 calendar days before today, so a lunch 7 days ago is still assumed and one 8 days ago is logged. A check uses the same limit.
- Each batch stores up to which day everything is logged, in the same write as the entries. The portion function gives those days nothing but still counts their meals as passed, so all later portions stay the same. The use plans stay, because starting them again as a check does would lose the changes of the last 7 days. The day is stored for batches without anything to log too, so that a skip undone later does not bring a settled day back.
- Entries made from settled days are untracked copies, also when a check logs them, because an edited or deleted food would otherwise change them. When the user deletes one, its food goes back to the batch if that is still open, and is spread over the meals of days that are not settled.
- A meal has ended when its time window is over. An all-day meal ends at midnight. Outside all time windows the nearest meal counts as the current one, as in the diary today.
- The last use plan is remembered for each food. Deleting a food or a meal removes it from there. A plan change counts as a choice too. Only what the user touched is remembered, so choosing just the meals of a food does not answer how long it lasts. A plan whose suited meals are all deleted suits every meal.
- The all-day meal chosen for food without suited meals applies to all such food at once, as changed meal times do. When it is deleted or no longer lasts all day, the time of day decides again.
- Assumed portions belong to the first profile. Several people eating from one stash is not supported yet.
- One query gives the logged and assumed food of a day. Home, the diary and the goal use it.
- The photo list from #82 gets a third result, the leftover check, which is preselected for food in the stash. The AI is offered assumed food first.
- Packaging weight is stored per food, because foods from public databases cannot be edited. It is set in the photo list or on the food's details, and it is subtracted by the app for eaten food and for leftovers.
- The daily goal is stored with the day it starts on, so past days keep theirs.
- The current meal card always shows today and follows the clock, whatever day is selected on Home. It cannot add food, because Home adds food to the selected day.
- Home has no button of its own for the leftover check. The photo button would open the same camera, so a second one only raises the question which is which. The check by hand opens from the stash. A bar at the bottom for the main actions is a separate idea (#149).
- The new Home cards join the existing order setting. The default order changes only for users who never changed it.

## Testing Decisions

- The portion function is tested with plain data in the fast core tests, including every scenario with numbers. One test checks over many random plans, skips and checks that portions plus logged food equal what was bought.
- Checks, skips and the change to diary entries after 7 days are tested as commands and resulting events, each also run twice.
- Tests set the clock and the time zone. Cases cover midnight, the change to summer time and a meal that runs past midnight.
- One device test covers the whole flow: add food, skip a meal, check what is left, and see the diary, stash and goal agree.
- The app is tested with no photo server set up.

## Risks / Trade-offs

- [The day looks hopeless right after shopping] → The goal card shows how much is assumed, and big purchases ask how long they last.
- [Checking every food becomes as much work as logging] → Only food that is really left needs a check, unchecked food needs nothing, and a skip is one tap. Whether this saves time is judged after two weeks of real use.
- [Assumed food hides meals eaten out] → Those are still logged by hand. Restaurant receipts are a later change.
- [Even splits do not match what was eaten on each day] → Accepted: the total is right, and any entry can be changed.
- [A photo of food in its packaging counts the packaging as food left] → A packaging weight (#87) fixes it. Until then the calories are slightly too low.
- [The phone's clock is far ahead when settled days are logged] → Days that have not come yet are logged too, and correcting the clock does not take that back. Nothing counts twice, and the user can delete the entries.
- [The daily goal is changed while the phone's clock is set back by days] → It applies from that wrong date on, so the later past days get it too. Only the goal shown for those days changes, not their food.
- [A view of the original app forgets assumed food after an update] → One test compares the day's total on Home, in the diary and on the goal card.
