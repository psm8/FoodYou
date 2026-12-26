## Purpose
Turns weights into the portion a person really had, so that small differences in cutting and pouring do not pile up in the stash.

## ADDED Requirements

### Requirement: Recognise a usual serving
As a person who makes the same sandwich every day, I want small weight differences ignored, so that my ingredients run out evenly.
The system SHALL log a weighed recipe as whole servings when the weight is within 15% of one serving from them. Otherwise it SHALL log the weight shown. The row SHALL show which one is used and let the user switch.

#### Scenario: slightly heavier sandwich
- **WHEN** a sandwich with a 135 g serving, 100 g of it bread, weighs 137 g
- **THEN** 1 serving is suggested, which takes 100 g of bread

#### Scenario: five sandwiches from one loaf
- **WHEN** five such sandwiches of 130 g to 140 g are logged from a 500 g bread
- **THEN** no bread is left in the stash

#### Scenario: two sandwiches
- **WHEN** the scale shows 272 g
- **THEN** 2 servings are suggested

#### Scenario: unusual size
- **WHEN** the scale shows 200 g
- **THEN** 200 g of the recipe is suggested, with every ingredient scaled

### Requirement: Weigh cooked meals
As a person who weighs rice after cooking, I want the added water ignored, so that a cooked portion is not logged as too much.
The system SHALL let the user store an optional ready weight for a whole recipe. A weighed recipe that has one SHALL be converted from ready weight to the weight of its ingredients. Single foods SHALL always count as weighed.

#### Scenario: cooked portion
- **WHEN** a recipe has 4 servings, 800 g of ingredients and a ready weight of 1200 g, and the scale shows 300 g
- **THEN** 1 serving is suggested

#### Scenario: no ready weight
- **WHEN** a recipe without a ready weight is weighed
- **THEN** the weight is compared with the weight of its ingredients

### Requirement: Suggest a serving without a scale
As a person who ate my usual sandwich away from the scale, I want one serving suggested, so that a photo is still enough.
The system SHALL suggest 1 serving, marked "no scale", when a known recipe is photographed as "eaten" without a scale. For any other photo without a scale the weight SHALL stay empty.

#### Scenario: sandwich on a plate
- **WHEN** the user photographs a known sandwich as "eaten" and no scale is visible
- **THEN** 1 serving is suggested and marked "no scale"

#### Scenario: bread without a scale
- **WHEN** the user photographs bread and no scale is visible
- **THEN** the weight stays empty

### Requirement: Suggest a recipe from its ingredients
As a person who weighs only the bread, I want the app to offer my sandwich, so that one tap logs all of it.
The system SHALL offer up to 3 recipes when an eaten amount is within 15%, or 5 g if that is more, of what whole servings contain. The foods alone SHALL always be offered and stay selected until the user picks a recipe.

#### Scenario: bread for one sandwich
- **WHEN** 100 g of bread is eaten and a sandwich has 100 g of bread per serving
- **THEN** "1 sandwich" and "just bread" are offered

#### Scenario: bread for two sandwiches
- **WHEN** 200 g of bread is eaten
- **THEN** "2 sandwiches" and "just bread" are offered

#### Scenario: no recipe fits
- **WHEN** 40 g of bread is eaten and no recipe is close to that
- **THEN** only bread is logged and nothing else is offered

### Requirement: Match several ingredients at once
As a person who weighed bread and extra ham, I want the sandwich and the rest, so that both are right with one tap.
The system SHALL match all foods in the list together. A recipe SHALL need one food that fits it and no food below its share. What is left over from 5 g SHALL be logged as that food alone.

#### Scenario: extra ham
- **WHEN** 100 g of bread and 30 g of ham are eaten and a sandwich has 100 g of bread and 10 g of ham
- **THEN** "1 sandwich and 20 g of ham" is offered

#### Scenario: small difference
- **WHEN** 100 g of bread and 13 g of ham are eaten
- **THEN** "1 sandwich" is offered without extra ham

#### Scenario: food outside the recipe
- **WHEN** 100 g of bread and an apple of 150 g are eaten
- **THEN** "1 sandwich" is offered and the apple is logged separately

### Requirement: Log a suggested recipe
As a person who picked a suggested recipe, I want all its ingredients handled, so that I do not weigh each one.
The system SHALL log the recipe instead of the matched foods and subtract all its ingredients as for any logged recipe. This SHALL work for both "eaten" and "what's left".

#### Scenario: sandwich picked after weighing the leftover bread
- **WHEN** the bread batch holds 500 g, 403 g is left and the user picks "1 sandwich"
- **THEN** one sandwich is logged, the bread batch holds 400 g, and ham, tomato and ketchup go down by one serving

### Requirement: Put the likeliest recipe first
As a person with many recipes, I want the likely one on top, so that I rarely have to look for it.
The system SHALL order suggestions by how many of the weighed foods they contain, then by how closely the amounts fit, then by how often the recipe was logged in the last 30 days, then by how many of its other ingredients are in the stash.

#### Scenario: two recipes fit equally
- **WHEN** a sandwich and toast both use 100 g of bread and the sandwich was logged more often
- **THEN** the sandwich is offered first
