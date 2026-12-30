## MODIFIED Requirements

### Requirement: Log eaten food
As a person who weighed a portion, I want it taken from my stash, so that the stash stays right.
The system SHALL log the food of a photo in the diary, which takes it from the stash, when the user says that it was eaten. A photo SHALL NOT mean "eaten" unless the user says so. What it means otherwise is described in `leftover-check`.

#### Scenario: food is eaten
- **WHEN** the user changes a photo of 30 g of ham to "eaten" and confirms, and the stash holds 100 g
- **THEN** 30 g is logged and the stash holds 70 g

#### Scenario: meaning is not changed
- **WHEN** the user confirms a photo of 30 g of ham without changing its meaning, and the stash holds 100 g
- **THEN** the 30 g counts as what is left, and the stash holds 30 g
