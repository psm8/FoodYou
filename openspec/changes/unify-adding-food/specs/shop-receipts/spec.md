## ADDED Requirements

### Requirement: Fill in the form from a receipt line
As a person matching a product, I want the form I know from adding food, so that there is nothing new to learn.
The system SHALL open a receipt line in the same form as food added by hand, filled in with what is known of its food, amount and use plan. Saving it SHALL apply to that line and its product, and SHALL NOT touch a list of foods the user is still adding. Known products SHALL be added without opening it.

#### Scenario: unmatched line
- **WHEN** the user opens the line "JogNatTyp400" and the server suggested a natural yoghurt with 400 g
- **THEN** the form shows that yoghurt with 400 g, and saving it matches the product

#### Scenario: receipt arrives while adding food
- **WHEN** a receipt arrives while the user has three foods in an unsaved list
- **THEN** its known food is added to the stash and the list still has three foods
