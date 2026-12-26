## Purpose
Lets a person log food by photographing it on a scale, so that the diary and the stash stay right without typing.

## ADDED Requirements

### Requirement: Say what the photos mean
As a person who weighs food before or after a meal, I want to say which it was, so that the right amount is logged.
The system SHALL ask for "eaten", "what's left" or "thrown away" before the first photo, with none preselected. The choice SHALL apply to all photos taken together and be changeable for each one.

#### Scenario: no choice yet
- **WHEN** the user opens the camera for scale photos
- **THEN** a photo can be taken only after one of the three is chosen

#### Scenario: one photo differs
- **WHEN** three photos are taken as "what's left" and the user changes one to "thrown away"
- **THEN** the other two stay "what's left"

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
The system SHALL collect photos in a list, each next to its food and weight, and save nothing until the user confirms. Food, weight, packaging, meal, day and stash source SHALL be changeable, and rows removable. The meal SHALL default to the one that fits the current time.

#### Scenario: three ingredients
- **WHEN** the user photographs bread, ham and tomato and confirms
- **THEN** all three are saved to the same meal

#### Scenario: list is closed
- **WHEN** the user leaves the list without confirming
- **THEN** the diary and the stash are unchanged

### Requirement: Log eaten and thrown away food
As a person who weighed a portion, I want it taken from my stash, so that the stash stays right.
The system SHALL log "eaten" food in the diary, which takes it from the stash. "Thrown away" SHALL lower the stash by the weight and leave the diary unchanged.

#### Scenario: food is eaten
- **WHEN** the user confirms 30 g of ham as "eaten" and the stash holds 100 g
- **THEN** 30 g is logged and the stash holds 70 g

#### Scenario: food is thrown away
- **WHEN** the user confirms 30 g of ham as "thrown away" and the stash holds 100 g
- **THEN** the stash holds 70 g and nothing is logged

### Requirement: Log what is missing from the leftovers
As a person who cooks first and weighs later, I want the eaten amount worked out from what's left, so that one photo after the meal is enough.
The system SHALL log the difference between the batch and the weight left as eaten. The oldest batch with food left SHALL be preselected. A difference under 5 g SHALL change nothing.

#### Scenario: part of a pack is eaten
- **WHEN** the batch holds 100 g and the user confirms that 70 g is left
- **THEN** 30 g is logged and the batch holds 70 g

#### Scenario: already logged with a recipe
- **WHEN** a sandwich took 10 g of ham, the batch holds 90 g and the photo shows 88 g
- **THEN** nothing more is logged and the batch still holds 90 g

#### Scenario: food is not in a stash
- **WHEN** the user picks "what's left" for a food no stash has
- **THEN** the row says so and offers to add the shown amount to the stash

### Requirement: Notice more food than expected
As a person whose photo includes a wrapper, I want to be told when the weight cannot be right, so that my stash does not grow by mistake.
The system SHALL warn when the weight left is higher than the batch holds, and SHALL raise the batch only after the user confirms.

#### Scenario: wrapper is included
- **WHEN** the batch holds 100 g and the photo shows 112 g left
- **THEN** the row says that packaging may be included

### Requirement: Packaging weight is optional
As a person who weighs food in its pack, I want the pack's weight subtracted when it is known, so that the amount is right.
The system SHALL let the user store a packaging weight for any food and never require it. It SHALL subtract it when packaging is visible, and show this with a way to switch it off. Without one it SHALL use the weight shown and say that packaging may be included.

#### Scenario: packaging weight is known
- **WHEN** ham with a 12 g packaging weight is photographed in its pack at 82 g
- **THEN** the row shows 70 g and that 12 g was subtracted

#### Scenario: packaging weight is unknown
- **WHEN** ham without a packaging weight is photographed in its pack at 82 g
- **THEN** the row shows 82 g and says that packaging may be included

#### Scenario: food is out of its pack
- **WHEN** ham with a packaging weight is photographed on a plate
- **THEN** nothing is subtracted

### Requirement: Finish a pack
As a person holding an empty pack, I want to clear it in one tap, so that a few grams that do not exist leave my stash.
The system SHALL offer "Finished" on a batch, which archives it and leaves the diary unchanged.

#### Scenario: stash is slightly off
- **WHEN** a batch shows 12 g and the user taps "Finished"
- **THEN** the batch is archived and nothing is logged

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
