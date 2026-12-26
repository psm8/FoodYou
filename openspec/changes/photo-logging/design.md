# Design

## Context

Stash subtraction, recipe subtraction and corrections already react to diary entries, so photo logging only has to produce the right entry or correction. A recipe's serving weight is the sum of its ingredients divided by its servings. The photo server lives in the private repository `foodyou-server`, which owns the interface and everything about the AI model.

## Implementation Decisions

- The app sends each photo with a list of foods to choose from: foods in the stash, then favourites, then recently logged foods and recipes, up to 50. The server answers with one of them, an unknown loose food by its English name, an unknown package or an unknown meal.
- The server reports what is visible and does no food arithmetic. The app subtracts packaging, converts ready weight, calculates the difference and matches portions, so these rules can be tested without a server.
- Photos are sent as soon as they are taken, so the list is mostly filled in when the last one is done. They are shrunk to 1280 px on the long side first.
- Photos and their links are kept by the server. The app keeps only the photos in the open list and the confirmations not yet delivered.
- The confirmation holds the food on the photo and the diary entry separately: a photo of bread stays an example of bread even when a sandwich was logged.
- The server address and key are stored encrypted, like the Open Food Facts login.
- "Eaten" creates a diary entry. "What's left" and "thrown away" are stash corrections with their existing reasons, and "Finished" is a correction to zero as "wrong count".
- A recipe picked for "what's left" becomes a normal recipe entry whose source is the stash of the weighed batch. The gap between the serving and the scale is left alone, and the next photo picks it up.
- A recipe that is also in the stash as a dish is not suggested from its ingredients, because logging it would take the dish and leave the ingredients unchanged.
- Ready weight is an optional field of the recipe. It is converted once, right after reading, so dishes in the stash and servings keep using the weight of the ingredients.
- Packaging weight belongs to photo logging and is stored per food, because foods from public databases cannot be edited. It is set in the list or on the food's details.
- Portion matching is one function from weights and recipes to suggestions.
- Photo logging assumes that one person eats from the stash. Stash sharing between profiles stays as it is.

## Testing Decisions

- App work starts after the photo test in `foodyou-server` has passed.
- Portion matching, ready weight, packaging and leftover rules are tested with plain data in the fast core tests, including every scenario with numbers.
- The app is tested against a fake server that returns fixed answers and failures.
- One device test per flow: several photos as eaten, what's left, thrown away, and a recipe picked from its ingredients.

## Risks / Trade-offs

- [A misread weight looks believable, such as 130 for 180] → Nothing is saved without confirming, and the photo stays next to the weight.
- [Without a packaging weight, the first "what's left" photo of a pack logs too little] → The row says so. Later photos of that pack are right, because both weights include it, and "Finished" clears the rest.
- [Someone who always cuts thick slices runs out of bread before the stash does] → A "what's left" photo or "Finished" corrects it.
- [Calories of a usual serving can be off by up to 15%] → Accepted; differences even out, and the user can switch to the exact weight.
- [A cooked meal loses more or less water than usual] → Accepted; the ready weight can be changed.
- [New stored events cannot be renamed later] → Names follow the glossary terms.
