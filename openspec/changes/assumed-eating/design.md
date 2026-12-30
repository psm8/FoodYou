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
- All foods checked in one list are stored in one write, also food added as new, with a batch ID fixed before saving. So a list that comes back after the app was closed can be changed and saved again without adding anything twice.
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
- What a photo means can be changed for each one, and nothing is asked before the first. This replaces the question in photo-logging. "Left" is preselected for food in a stash and "add as new" for other food. So food that was just eaten takes one more tap. The preselection follows another food the user picks, until the user chooses a meaning.
- The weight is always the weight of the thing named. "Thrown away" shows what was thrown away, not what is left. It lowers the oldest batches and logs nothing, and the use plan goes on, because nobody said what is left. When only that was photographed and it is within 5 g of what the stash has, all of it is taken.
- A photo checks all batches of the food in one stash, as the check by hand does, and not the oldest batch as in photo-logging. It is the first stash that has the food, and the user can choose another one that has it. New food goes to the same stash, or to the first one when no stash has the food. "Left" and "thrown away" cannot be saved for food no stash has.
- Photos of the same food in one list show different food. Within one stash their order does not matter. When several stashes have the food and no stash was chosen, eaten photos take it in the order of the list. After new dishes took their ingredients, eaten food leaves the stash first, then the rest is compared with what is left, and new food is added last:
  - Two times "left" are two packs, and their weights are added up.
  - With "left" and "eaten", the eaten photo is logged for the chosen meal and only the rest of what is gone for the past meals.
  - With "left" and "thrown away", the part thrown away is not logged.
  - With "left" and "add as new", the new food is neither compared nor logged.
  - "Eaten" never takes from food added as new in the same list. When no stash had the food, the entry is stored as not from a stash.
  - What an eaten photo takes from a batch for the current meal counts as that meal's food of that batch, so what is left of that batch goes to the next one. Another batch of the food can still be assumed for the current meal, as in the check by hand.
- The row of a photo compares the scale with the stash by the same rule as saving: what the stash has, without what the list says was eaten from it or thrown away. It warns when there is more.
- A difference under 5 g between a photo and the stash counts as nothing eaten, as in photo-logging. The check by hand is exact.
- Photos are stored like a check by hand, and an event for each photo in the same write says that it is saved. A repeated save leaves those photos out, also when they mean something else by then, and a list that comes back shows them as saved. Without it, thrown away food would be taken twice, and new food added in between would be logged as gone.
- All photos of a list are stored in one write. The batch of new food gets its ID from the photo. When the app is killed after the write but before the stash list is updated, restoring the photo list brings the batch back. If the list is never restored, the batch stays missing from the stash list, although it is stored.
- Every place that adds a newly cooked recipe offers to take its ingredients out: the list of foods to add, the dialog on the recipe's details, the check by hand and a photo. Adding a used-up dish again from a diary entry does not, because it is not cooked again.
- A dish takes the ingredients that a diary entry of the same recipe and amount would take: from the first stash that has the food, oldest batch first, and a recipe inside the recipe as itself when a stash has it, or else as its ingredients. An earlier batch of the same dish is not an ingredient. It takes what is there and nothing for the rest.
- The offer follows the amount and the stashes while it is open. Saving works it out again, so it never takes more than there is.
- A dish takes its ingredients unless the user declines, also when an earlier dish in the list left nothing to offer. When that dish is removed, declined or changed, the later one takes them. The list shows what each dish takes, so this is never hidden.
- The dish, what it takes and the use plans are stored in one write. The batch ID is fixed before saving, so a repeated save adds and takes nothing twice.
- A dish lowers the coming portions of an ingredient and leaves the meals that were over when it was cooked. What it used is stored with the use plan for this. When it needs more than the coming meals had, the rest comes from the past ones, the latest first, because that food was in the pot and not eaten. Taking it from all of them evenly would change the recent days each time a settled day is logged. Days already in the diary stay.
- In a list with a dish and the rest of its ingredients, the dish takes its share first and the rest is compared after that. So food in the dish is not logged as eaten. When more is left than the recipe says, the dish used less. The check by hand shows what the dishes in the list leave. Confirming that amount means nothing was eaten, so it follows when a dish is removed or declined. Another amount is what is really there, also when it is all the stash had before the dish. Food added as new in the same list is not used for the dish.
- What is left is compared and stored as weight, never as servings. A cooked dish is converted to the weight of its ingredients once, when the scale is read.
- The server learns the food and weight of every photo. It has no meaning for new food, which is sent as "left". Only eaten food has a diary entry to send.
- The camera offers the check by hand before the first photo, also when the permission for the camera is refused. Without a connection the row of a photo can be filled in by hand too.
- Packaging weight is stored per food, because foods from public databases cannot be edited. It is set in the photo list or on the food's details, and it is subtracted by the app for eaten food and for leftovers. All profiles share it, because a pack weighs the same for everyone. An empty field or zero removes it, and so does deleting the food.
- A packaging weight entered in the photo list counts at once for every photo of that food in the list, and is stored in the same write as the photos. Leaving the list forgets it. On the food's details it is stored at once.
- Packaging is subtracted once for each photo, whatever the weight means, before a cooked dish is converted. Everything after that uses the weight of the food alone: the stash, the diary, the comparison with its 5 g, and the ingredients of a dish. Several packs in one photo still count as one, because the server does not count them, so the weight is typed without packaging then and the switch turned off.
- Packaging is subtracted when the server saw it, unless the user switched it off, also after the user corrected the weight. The line and the switch show it. The server can miss packaging, so every photo with a known food offers to enter a packaging weight. Without packaging seen, or when the photo was not read, the switch is off and the row does not claim that there is any. The choice survives another weight and a retry, but not another food.
- Packaging that weighs as much as the scale shows, or more, cannot be right. The photo cannot be saved until one of the weights is corrected or the switch is turned off.
- The server gets the weight of the food without packaging, as its interface asks. It already knows what the scale shows.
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
- [A photo of food in its packaging counts the packaging as food left] → A packaging weight fixes it. Without one the row says that packaging may be included, and the calories are slightly too low.
- [A pack was added with its packaging counted, before the packaging weight was known] → The next check logs those grams as eaten, once. Accepted; the amount in the stash can be corrected first.
- [The phone's clock is far ahead when settled days are logged] → Days that have not come yet are logged too, and correcting the clock does not take that back. Nothing counts twice, and the user can delete the entries.
- [The daily goal is changed while the phone's clock is set back by days] → It applies from that wrong date on, so the later past days get it too. Only the goal shown for those days changes, not their food.
- [A view of the original app forgets assumed food after an update] → One test compares the day's total on Home, in the diary and on the goal card.
