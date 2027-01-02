## MODIFIED Requirements

### Requirement: Tell new food from leftovers
As a person who bought the same food again, I want to add it instead, so that it is not taken for leftovers.
The system SHALL offer "add as new" for each photo and each food checked by hand. It SHALL preselect it for food that is not in the stash, and for every photo taken while adding food to a stash. Food added by search or barcode SHALL always be new, without asking.

#### Scenario: second pack
- **WHEN** the stash has 100 g of ham and the user confirms a photo showing 300 g with "add as new"
- **THEN** the stash has 400 g of ham and nothing is logged as eaten

#### Scenario: food found later
- **WHEN** the user photographs a salad that left the stash a week ago
- **THEN** "add as new" is already selected

#### Scenario: photo while adding
- **WHEN** the stash has 100 g of ham and the user opens the camera from the stash's add button and photographs 300 g of ham
- **THEN** "add as new" is already selected

#### Scenario: barcode while adding
- **WHEN** the stash has 100 g of ham and the user scans ham in the list
- **THEN** the form does not ask what the amount means, and the ham is added as new
