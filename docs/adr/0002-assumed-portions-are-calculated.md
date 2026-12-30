# Assumed portions are calculated and kept out of the diary

Food in a stash counts as eaten until the user says otherwise, so one bag of rice appears in hundreds of meals, and every check or skip changes the coming ones. Assumed portions are therefore not stored. They are calculated from what is left in the batch, its use plans, the last check and the skips: each meal gets the amount remaining divided by the meals remaining. A check, or 7 days without one, turns the past ones into ordinary diary entries, and from then on only the user changes them.

What is left in a batch thus means "not logged yet", and its assumed portions always add up to it. Logged food can never be counted twice.

## Considered options

- Assumed portions as ordinary diary entries: every check would rewrite many entries, each of which the stash and the synchronizers react to, and the app could no longer tell its guesses from what the user said.
- Storing the portions separately: they would have to be updated by a background job and could disagree with the batch.

## Consequences

- Every view that adds up a day has to include assumed portions. A view that reads only diary entries shows too little for the last 7 days.
- Changing the times of meals can move assumed portions of the last 7 days.
- Past portions become entries when the app is opened, not exactly after 7 days.
- Food found after it was logged is added as new, because its batch is closed. See ADR-0001.
