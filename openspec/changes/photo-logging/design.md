# Design

## Context

Stash subtraction, recipe subtraction and corrections already react to diary entries, so photo logging only has to produce the right entry. A recipe's serving weight is the sum of its ingredients divided by its servings. The photo server lives in the private repository `foodyou-server`, which owns the interface and everything about the AI model.

## Implementation Decisions

- The app sends each photo with a list of foods to choose from: foods in the stash, then favourites, then recently logged foods and recipes, up to 50. The server answers with one of them, an unknown loose food by its English name, an unknown package or an unknown meal.
- The server reports what is visible and does no food arithmetic. The app converts ready weight and matches portions, so these rules can be tested without a server.
- Photos are sent as soon as they are taken, so the list is mostly filled in when the last one is done. They are shrunk to 1280 px on the long side first.
- Photos and their links are kept by the server. The app keeps only the photos in the open list and the confirmations not yet delivered.
- The confirmation holds the food on the photo and the diary entry separately.
- The server address and key are stored encrypted, like the Open Food Facts login.
- Confirming a photo creates a diary entry.
- Ready weight is an optional field of the recipe. It is converted once, right after reading, so dishes in the stash and servings keep using the weight of the ingredients.
- Portion matching is one function from a weight and a recipe to a portion.
- Photo logging assumes that one person eats from the stash. Stash sharing between profiles stays as it is.

## Testing Decisions

- App work starts after the photo test in `foodyou-server` has passed.
- Portion matching and ready weight are tested with plain data in the fast core tests, including every scenario with numbers.
- The app is tested against a fake server that returns fixed answers and failures.
- One device test covers the flow: several photos confirmed together.

## Risks / Trade-offs

- [A misread weight looks believable, such as 130 for 180] → Nothing is saved without confirming, and the photo stays next to the weight.
- [A photo of food in its packaging counts the packaging as food] → The weight can be changed by hand until packaging weight exists (#87).
- [Someone who always cuts thick slices runs out of bread before the stash does] → Correcting the amount in the stash fixes it.
- [Calories of a usual serving can be off by up to 15%] → Accepted; differences even out, and the user can switch to the exact weight.
- [A cooked meal loses more or less water than usual] → Accepted; the ready weight can be changed.
- [New stored events cannot be renamed later] → Names follow the glossary terms.
