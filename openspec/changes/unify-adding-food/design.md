# Design

## Context

Every way of adding food already plans its eating. Only batches from before assumed eating have no use plan, and several screens and rules exist just for them. Hand-added food, photos and receipt lines each have their own screen, although they ask for the same things and already share the amount dialog in part.

## Implementation Decisions

- Batches without a use plan get one on each app start, before settled days are logged. This also covers a restored backup. It waits until there is a profile and a meal plan, and can be repeated.
- Such a plan starts on the day it is made, so days that are over do not change. Without a remembered use period it holds a week and not one meal, because these batches can be large. That week is not remembered as the user's choice.
- After that, a batch without a use plan is an error and no screen has a case for it: the "assumed" mark in the stash list, the button to set a first plan, and the day and meal of a correction go away.
- One form takes a food to add and gives back a changed one. It does not know whether the values came from the user, a photo or a receipt. The caller adds what only it needs: the photo and its meaning, or the piece and weight of a receipt line.
- The list holds foods to add and photos in the order they were added. It replaces the lists of both old screens, survives the app being closed in the background, and is saved in one write with the existing rules for photos: new dishes take their ingredients first, then eaten food is logged, then leftovers are compared.
- New food of the whole list goes to one stash. A photo that is a leftover check or thrown away food still says which stash it is about, when more than one has the food.
- Where the list was opened decides what a new photo means: new food from the stash, a guess from Home. The user can change it on each photo.
- The camera button in the list is hidden without a photo server, as on Home.
- A receipt line opens the form on the receipt's own screen and is saved there, never through the list.
- Nothing changes in what is sent to the photo server: a confirmed photo already carries the food and weight the user saved, whether or not the guess was right.
- Work starts on the last branch of `shop-receipts` and moves to `main` once that is merged.

Entries accepted without a warning:

- The same food twice in one list, by barcode and by photo. Two packs are as likely as a mistake.
- Old food that is long gone but still in the stash counts as eaten for a week. A leftover check or "thrown away" corrects it.

## Testing Decisions

- Giving old batches a use plan is tested on stored events: no remembered period, a remembered one, a second start, no profile yet, and an empty batch.
- The list is tested through its view model with a fake photo server: hand-added food and photos saved together, a photo opened from the stash and from Home, and a restored list that was saved before.
- The form is tested once for what it fills in and gives back, not again for each caller.
- One device test covers the flow: scan one food, photograph another, change the guess, save both.

## Risks / Trade-offs

- [The receipts work changes in review and the new branches have to follow] → The first tickets touch no receipt screens. The receipt line comes last.
- [Calories jump on the first start after the update] → It is spread over a week, and nothing before that day changes.
- [Two screens become one large one] → The form, the list and the camera stay separate parts.
