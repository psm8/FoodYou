# Stash food is held in batches that close for good when used up

Diary entries get corrected long after the food is gone. If the stash kept one running amount per food, fixing the size of bread eaten three months ago would add food to the loaf bought yesterday. So every purchase is its own batch with the date it was added, each diary entry remembers which batches it used, and an edit changes only those batches. A batch that reaches zero because food was taken or corrected is archived and never changes again. A corrected package or serving size is the exception: it can leave nothing in a batch, but the batch stays open, because correcting the size back brings the food back.

## Considered options

- One amount per food and stash, with the used-up row kept and refilled by the next purchase: old corrections leak into food bought later.
- Reopening a used-up batch for a day, so that a fresh mistake can be undone: more rules to explain for a case the user can fix by adding the food again.

## Consequences

- Correcting an entry that emptied a batch does not bring the food back. The user adds it again as a new batch.
- The same food can appear as several batches in one stash.
