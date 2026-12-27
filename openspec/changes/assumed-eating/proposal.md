# Proposal

## Why

Food diaries fail because every meal has to be logged after it is eaten, so people forget, give up or leave things out. When food counts as eaten from the moment it is bought and only proof of leftovers lowers it, buying is all that must be logged and forgetting no longer hides calories.

## What Changes

- Food added to a stash counts as eaten by itself: in one meal, or spread evenly over a use period such as a week or three months.
- A food can be suited to certain meals, such as pancakes to breakfast. The app remembers this and the use period for the next purchase.
- A leftover check, by photo or typed, says what is really left. What is gone is logged evenly over the meals that have passed, and the rest moves forward.
- An optional packaging weight for each food, subtracted when a photo shows the food in its pack.
- One tap says that a food or a whole meal was not eaten. The food is then spread over fewer remaining meals.
- After 7 days, assumed food becomes ordinary diary entries that the app no longer changes by itself. The user can change any day, however old.
- New Home cards: a daily calorie goal, a large leftover check button and the current meal. Cards can be ordered as before, with a new default order.
- Adding a cooked dish to a stash can take its ingredients out, so that they are not counted twice.
- Everything except reading photos works without a server.

Not included: reading receipts, estimating restaurant meals, working out a dish from a photo of a plate, photos of a whole shelf, sharing food with other people, challenges and badges, AI on the phone, and the new name and identity of the app.

## Capabilities

### New Capabilities
- `assumed-eating`: how stash food is counted as eaten over meals and days, skipping it, and when it becomes a diary entry
- `leftover-check`: telling the app what is really left, by photo or typed
- `daily-goal`: the calorie goal and the Home cards around it

### Modified Capabilities
- `stash`: adding food now affects the day's calories, "eaten" corrections are spread over meals, and a dish can replace its ingredients
- `photo-logging`: a photo is logged as eaten only when the user says so, because it now shows what is left by default

## Impact

- A new module of our own for the rules, next to the original app's code, and new screens and Home cards in the app.
- Every place that shows a day's food or calories also shows assumed food.
- Builds on the finished photo work: reading a photo (#81), several photos in one list (#82), ready weight and usual servings (#84), and loose food (#86).
- Replaces #83. #85 is set aside, because bought ingredients are already counted. Takes over packaging weight (#87) from the photo work; it follows the leftover check by photo.
- Food already in a stash before this change is not assumed eaten until it gets a use period.
