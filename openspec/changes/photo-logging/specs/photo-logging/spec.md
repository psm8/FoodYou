## Purpose
Lets a person log food by photographing it on a scale, so that the diary and the stash stay right without typing.

## ADDED Requirements

### Requirement: Fill in food and weight
As a person at the scale, I want the food and weight read from the photo, so that I do not search or type.
The system SHALL suggest a product or recipe the user already has and the weight shown on the scale. What it cannot tell SHALL stay empty and be pointed out.

#### Scenario: known food
- **WHEN** the user photographs ham on a scale showing 30 g
- **THEN** the list shows that ham with 30 g

#### Scenario: unreadable scale
- **WHEN** glare hides the digits
- **THEN** the food is filled in and the weight is empty and marked as unreadable

### Requirement: Never guess an unknown meal
As a person who cooks, I want no made-up dishes, so that my diary holds only meals I entered.
The system SHALL say that it does not know a prepared meal that matches none of the user's recipes, fill in only the weight and offer to pick or create a recipe.

#### Scenario: new stew
- **WHEN** the user photographs a stew that is not among the recipes, on a scale showing 350 g
- **THEN** the row says the meal is unknown, shows 350 g and suggests no food

### Requirement: Look up loose food
As a person eating an apple for the first time, I want it found for me, so that fruit and vegetables need no typing.
The system SHALL look up recognised loose food that the user does not have in the built-in food database, then in FoodData Central. The best match SHALL be preselected and changeable. Unknown packaged products SHALL lead to the barcode scanner.

#### Scenario: first tomato
- **WHEN** the user photographs a tomato at 120 g and has no tomato
- **THEN** the best matching tomato is selected with 120 g, and other matches can be chosen

#### Scenario: unknown package
- **WHEN** the photo shows a packaged product the user does not have
- **THEN** the row offers to scan its barcode

### Requirement: Confirm several photos together
As a person who weighs three ingredients after a meal, I want one list to check, so that I confirm once.
The system SHALL collect photos in a list, each next to its food and weight, and save nothing until the user confirms. Food, weight, meal, day and stash source SHALL be changeable, and rows removable. The meal SHALL default to the one that fits the current time.

#### Scenario: three ingredients
- **WHEN** the user photographs bread, ham and tomato and confirms
- **THEN** all three are saved to the same meal

#### Scenario: list is closed
- **WHEN** the user leaves the list without confirming
- **THEN** the diary and the stash are unchanged

### Requirement: Log eaten food
As a person who weighed a portion, I want it taken from my stash, so that the stash stays right.
The system SHALL treat every photo as food that was eaten and log it in the diary, which takes it from the stash.

#### Scenario: food is eaten
- **WHEN** the user confirms 30 g of ham and the stash holds 100 g
- **THEN** 30 g is logged and the stash holds 70 g

### Requirement: Remember confirmed photos
As a person who corrects the app, I want it to learn from that, so that the same food is recognised next time.
The system SHALL send the food the user confirmed for each photo to the server, and repeat this later when it fails. Deleting a product or recipe SHALL delete its photos. The settings SHALL offer to delete all photos.

#### Scenario: corrected food
- **WHEN** the user corrects "salami" to "ham" and confirms
- **THEN** the photo is remembered as ham

#### Scenario: connection is lost after the photo
- **WHEN** the user confirms without a connection
- **THEN** the entry is saved at once and the photo is remembered when the connection returns

### Requirement: Work without the server
As a person with no signal, I want to log anyway, so that a failed photo does not cost me the entry.
The system SHALL add the photo with empty fields when recognition fails, say why, and offer to try again.

#### Scenario: phone is offline
- **WHEN** the user takes a photo without a connection
- **THEN** the row says there is no connection and can be filled in by hand

### Requirement: Send photos only when set up
As a person who does not use photos, I want nothing sent, so that the app works as before.
The system SHALL hide photo logging until the user enters a server address and key, and SHALL say that the server keeps the photos and passes them to an AI provider.

#### Scenario: not set up
- **WHEN** no server is entered
- **THEN** no photo button is shown and nothing is sent

#### Scenario: wrong key
- **WHEN** the user saves a key the server rejects
- **THEN** the settings say that the key is wrong
