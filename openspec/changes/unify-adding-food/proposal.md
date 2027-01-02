# Proposal

## Why

Food can be added to a stash on four different screens, and some old food in it does not count as eaten, so it is hard to tell what adding food does. With one form that photos and receipts only fill in, and every food in a stash assumed eaten, there is one thing to learn and less to type.

## What Changes

- Every batch has a use plan. Food from before assumed eating gets one on the next start of the app, counted from that day, with the use period last chosen for the food or else a week.
- The stash list no longer marks food as assumed eaten, because all of it is. Lowering an amount as "eaten" always works like a leftover check, so it no longer asks for a day and a meal.
- One form for a food to add: the food, its amount and how long it lasts. It opens from the stash, from a food's own page, from a photo and from a receipt line.
- One list replaces the separate screens for adding foods and for scale photos. Foods found by search or barcode and photos are collected in it and saved together, into one stash.
- The stash's add button gets the camera. Photos taken there start as new food. The camera on Home opens the same list and still guesses what a photo means.
- Only a form that came from a photo asks what the amount means: left, eaten, thrown away or new.
- A receipt line opens the same form, filled in, and is saved to its receipt. Known products are still added without asking.

Not included: the add and quick add buttons of a meal, filling in the amount of a photo without a scale (#178, next), a different stash for single foods of a list, and changes to the photo server.

## Capabilities

### New Capabilities

None.

### Modified Capabilities
- `stash`: one list for searched, scanned and photographed food; no food without a use plan
- `assumed-eating`: all food in a stash is assumed eaten, old food included
- `photo-logging`: photos fill in the shared form and can be mixed with food added by hand
- `leftover-check`: what a photo means depends on where the camera was opened
- `shop-receipts`: a receipt line uses the shared form

## Impact

- Builds on `shop-receipts`, which has to be merged and archived first.
- Replaces the screens for adding foods and for scale photos, and the form of a receipt line.
- Existing stashes change once: food without a use plan starts to count in the day's calories.
- Takes over part of #178: the form has the place for an estimated amount.
