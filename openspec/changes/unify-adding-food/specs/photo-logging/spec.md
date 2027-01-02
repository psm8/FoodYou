## MODIFIED Requirements

### Requirement: Confirm several photos together
As a person who weighs three ingredients after a meal, I want one list to check, so that I confirm once.
The system SHALL collect photos in a list, each next to its food and amount, and save nothing until the user confirms. Food added by search or barcode SHALL go into the same list. Everything filled in SHALL be changeable, and rows removable. The meal SHALL default to the one that fits the current time.

#### Scenario: three ingredients
- **WHEN** the user photographs bread, ham and tomato, marks them as eaten and confirms
- **THEN** all three are saved to the same meal

#### Scenario: photo and barcode
- **WHEN** the user photographs ham, scans a yoghurt and confirms
- **THEN** both are saved together

#### Scenario: list is closed
- **WHEN** the user leaves the list without confirming
- **THEN** the diary and the stash are unchanged

## ADDED Requirements

### Requirement: Fill in the form from a photo
As a person who adds food, I want a photo to fill in the form I already know, so that I only check it.
The system SHALL show what it read from a photo in the same form as food added by hand. What the user changes SHALL replace what was read and be sent to the server as what the photo really shows.

#### Scenario: guess is right
- **WHEN** the photo is read as ham with 300 g and the user saves
- **THEN** ham with 300 g is saved without typing

#### Scenario: guess is wrong
- **WHEN** the photo is read as salami and the user changes it to ham and saves
- **THEN** ham is saved and the server remembers the photo as ham
