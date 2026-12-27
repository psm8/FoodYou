# Portion Matching

Turns weights into the portion a person really had, so that small differences in cutting and pouring do not pile up in the stash.

## Problem Statement

No two portions weigh exactly the same. Logged by exact weight, small differences leave scraps of ingredients in the stash that do not exist, and water taken up in cooking counts as food.

## Solution

A recipe weighed close to its usual serving is logged as that serving, so its ingredients run out evenly. Recipes that change weight when cooked can have a ready weight, from which the weight of the ingredients is calculated.

## User Stories

### Story: Recognise a usual serving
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

### Story: Weigh cooked meals
As a person who weighs rice after cooking, I want the added water ignored, so that a cooked portion is not logged as too much.
The system SHALL let the user store an optional ready weight for a whole recipe. A weighed recipe that has one SHALL be converted from ready weight to the weight of its ingredients. Single foods SHALL always count as weighed.

#### Scenario: cooked portion
- **WHEN** a recipe has 4 servings, 800 g of ingredients and a ready weight of 1200 g, and the scale shows 300 g
- **THEN** 1 serving is suggested

#### Scenario: no ready weight
- **WHEN** a recipe without a ready weight is weighed
- **THEN** the weight is compared with the weight of its ingredients

### Story: Suggest a serving without a scale
As a person who ate my usual sandwich away from the scale, I want one serving suggested, so that a photo is still enough.
The system SHALL suggest 1 serving, marked "no scale", when a known recipe is photographed as "eaten" without a scale. For any other photo without a scale the weight SHALL stay empty.

#### Scenario: sandwich on a plate
- **WHEN** the user photographs a known sandwich as "eaten" and no scale is visible
- **THEN** 1 serving is suggested and marked "no scale"

#### Scenario: bread without a scale
- **WHEN** the user photographs bread and no scale is visible
- **THEN** the weight stays empty

## Implementation Decisions

- Portion matching is one function from a weight and a recipe to a portion.
- A recipe's serving weight is the sum of its ingredients divided by its servings.
- Ready weight is an optional field of the recipe. It is converted once, right after reading, so dishes in the stash and servings keep using the weight of the ingredients.

## Testing Decisions

- Portion matching and ready weight are tested with plain data in the fast core tests, including every scenario with numbers.

## Out of Scope

- Estimating weight without a scale.
- A ready weight for single foods.

## Further Notes

Accepted limits:

- Calories of a usual serving can be off by up to 15%. Differences even out, and the user can switch to the exact weight.
- Someone who always cuts thick slices runs out of bread before the stash does. Correcting the amount in the stash fixes it.
- A cooked meal can lose more or less water than usual. The ready weight can be changed.
