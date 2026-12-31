# Photo Logging

Lets a person log food by photographing it on a scale, so that the diary and the stash stay right without typing.

## Problem Statement

Typing every meal takes over an hour a day, which is why logging gets abandoned. A photo of food on a scale already holds the food and its weight.

## Solution

One or several scale photos are taken in a row and confirmed together in one list, with the foods and weights filled in. A photo shows what is left of a food unless the user says that it was eaten, thrown away or is new. Confirming updates the diary and the stash to match. A photo server set up by the user reads the photos and remembers the confirmed ones.

## User Stories

### Story: Fill in food and weight
As a person at the scale, I want the food and weight read from the photo, so that I do not search or type.
The system SHALL suggest a product or recipe the user already has and the weight shown on the scale. What it cannot tell SHALL stay empty and be pointed out.

#### Scenario: known food
- **WHEN** the user photographs ham on a scale showing 30 g
- **THEN** the list shows that ham with 30 g

#### Scenario: unreadable scale
- **WHEN** glare hides the digits
- **THEN** the food is filled in and the weight is empty and marked as unreadable

### Story: Never guess an unknown meal
As a person who cooks, I want no made-up dishes, so that my diary holds only meals I entered.
The system SHALL say that it does not know a prepared meal that matches none of the user's recipes, fill in only the weight and offer to pick or create a recipe.

#### Scenario: new stew
- **WHEN** the user photographs a stew that is not among the recipes, on a scale showing 350 g
- **THEN** the row says the meal is unknown, shows 350 g and suggests no food

### Story: Look up loose food
As a person eating an apple for the first time, I want it found for me, so that fruit and vegetables need no typing.
The system SHALL look up recognised loose food that the user does not have in the built-in food database, then in FoodData Central. The best match SHALL be preselected and changeable. Unknown packaged products SHALL lead to the barcode scanner.

#### Scenario: first tomato
- **WHEN** the user photographs a tomato at 120 g and has no tomato
- **THEN** the best matching tomato is selected with 120 g, and other matches can be chosen

#### Scenario: unknown package
- **WHEN** the photo shows a packaged product the user does not have
- **THEN** the row offers to scan its barcode

### Story: Confirm several photos together
As a person who weighs three ingredients after a meal, I want one list to check, so that I confirm once.
The system SHALL collect photos in a list, each next to its food and weight, and save nothing until the user confirms. Food, weight, meal, day and stash source SHALL be changeable, and rows removable. The meal SHALL default to the one that fits the current time.

#### Scenario: three ingredients
- **WHEN** the user photographs bread, ham and tomato and confirms
- **THEN** all three are saved to the same meal

#### Scenario: list is closed
- **WHEN** the user leaves the list without confirming
- **THEN** the diary and the stash are unchanged

### Story: Log eaten food
As a person who weighed a portion, I want it taken from my stash, so that the stash stays right.
The system SHALL log the food of a photo in the diary, which takes it from the stash, when the user says that it was eaten. A photo SHALL NOT mean "eaten" unless the user says so. What it means otherwise is described in `leftover-check`.

#### Scenario: food is eaten
- **WHEN** the user changes a photo of 30 g of ham to "eaten" and confirms, and the stash holds 100 g
- **THEN** 30 g is logged and the stash holds 70 g

#### Scenario: meaning is not changed
- **WHEN** the user confirms a photo of 30 g of ham without changing its meaning, and the stash holds 100 g
- **THEN** the 30 g counts as what is left, and the stash holds 30 g

### Story: Remember confirmed photos
As a person who corrects the app, I want it to learn from that, so that the same food is recognised next time.
The system SHALL send the food the user confirmed for each photo to the server, and repeat this later when it fails. Deleting a product or recipe SHALL delete its photos. The settings SHALL offer to delete all photos.

#### Scenario: corrected food
- **WHEN** the user corrects "salami" to "ham" and confirms
- **THEN** the photo is remembered as ham

#### Scenario: connection is lost after the photo
- **WHEN** the user confirms without a connection
- **THEN** the entry is saved at once and the photo is remembered when the connection returns

### Story: Work without the server
As a person with no signal, I want to log anyway, so that a failed photo does not cost me the entry.
The system SHALL add the photo with empty fields when recognition fails, say why, and offer to try again.

#### Scenario: phone is offline
- **WHEN** the user takes a photo without a connection
- **THEN** the row says there is no connection and can be filled in by hand

### Story: Send photos only when set up
As a person who does not use photos, I want nothing sent, so that the app works as before.
The system SHALL hide photo logging until the user enters a server address and key, and SHALL say that the server keeps the photos and passes them to an AI provider.

#### Scenario: not set up
- **WHEN** no server is entered
- **THEN** no photo button is shown and nothing is sent

#### Scenario: wrong key
- **WHEN** the user saves a key the server rejects
- **THEN** the settings say that the key is wrong

## Implementation Decisions

- The photo server lives in the private repository `kcalibi-server`, which owns the interface and everything about the AI model.
- The app sends each photo with a list of foods to choose from: foods in the stash with those assumed eaten first, then favourites, then recently logged foods and recipes, up to 50. The server answers with one of them, an unknown loose food by its English name, an unknown package or an unknown meal.
- The server reports what is visible and does no food arithmetic. The app converts ready weight and matches portions, so these rules can be tested without a server.
- Photos are sent as soon as they are taken, so the list is mostly filled in when the last one is done. They are shrunk to 1280 px on the long side first.
- Photos and their links are kept by the server. The app keeps only the photos in the open list and the confirmations not yet delivered.
- The confirmation holds the food on the photo, its weight without packaging, and the diary entry separately. Only eaten food has a diary entry. New food is sent as "left", because the server has no meaning for it.
- The server address and key are stored encrypted, like the Open Food Facts login.
- What a photo means, and how the photos of a list are saved together, is described in `leftover-check`.

## Testing Decisions

- The app is tested against a fake server that returns fixed answers and failures.
- One device test covers the flow: several photos confirmed together. It needs a device or emulator and is run before merging.

## Out of Scope

- Guessing meals the user has no recipe for.
- Suggesting a recipe from its weighed ingredients.
- Creating a product from its nutrition label.
- Building up a plate without zeroing the scale.
- One-tap logging of frequent meals.
- Saving without confirming.
- Estimating weight without a scale.
- Photo logging for several people. One person is assumed to eat from the stash.

## Further Notes

Accepted limits:

- A misread weight can look believable, such as 130 for 180. Nothing is saved without confirming, and the photo stays next to the weight.
- A photo of food in its packaging counts the packaging as food until the food has a packaging weight. The row says so.
