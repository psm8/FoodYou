# Proposal

## Why

Typing every meal takes over an hour a day, which is why logging gets abandoned. A photo of food on a scale already holds the food and its weight, so the app can fill in the entry and keep the stash right with a tap.

## What Changes

- Take one or several scale photos in a row and confirm them together in one list, with the foods and weights filled in.
- A photo means that the food was eaten. Confirming it logs the food and takes it from the stash.
- A recipe weighed close to its usual serving is logged as that serving, so its ingredients run out evenly.
- An optional ready weight for recipes that change weight when cooked.
- Loose food the user does not have yet, such as an apple, is looked up in the food databases.
- Settings for the photo server, which also remembers confirmed photos and uses them to recognise food later.

Not included: photos of what's left (#104) and packaging weight (#87), which belong to the `assumed-eating` change, suggesting a recipe from its weighed ingredients (#85), guessing meals the user has no recipe for, creating a product from its nutrition label, building up a plate without zeroing the scale, one-tap logging of frequent meals, saving without confirming, estimating weight without a scale, and photo logging for several people.

## Capabilities

### New Capabilities
- `photo-logging`: scale photos, confirming them and the server connection
- `portion-matching`: turning weights into servings of a recipe, and ready weight

### Modified Capabilities

None.

## Impact

- New photo-logging feature in the domain and app modules, with new stored events, a camera screen and a settings screen.
- Recipes get an optional ready weight.
- Needs the photo server from the separate repository `foodyou-server`, which defines the interface.
- Uses the stash's automatic subtraction and recipes (#64, #66), and needs #71 before release.
- The privacy policy, because photos leave the phone when the feature is on.
