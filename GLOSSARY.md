# Food You

A food diary app that makes logging nearly automatic: a few photos a day instead of typing.

## Language

### Stash

**Stash**:
A named place that holds food not eaten yet, such as home or work.
_Avoid_: Inventory, pantry, fridge

**Batch**:
One purchase or preparation of a food in a **Stash**, with the date it was added and the amount left.
_Avoid_: Stash item, stash entry

**Dish**:
A cooked recipe kept in a **Stash** as a **Batch** of its own, separate from its ingredients.
_Avoid_: Leftovers, prepared meal

**Stash priority**:
The order in which **Stashes** are searched when eaten food is subtracted.

**Stash source**:
Where a diary entry takes its food from: a **Stash**, one **Batch**, not from a stash, or automatic: every food from the first **Stash** in **Stash priority** that has it. Automatic unless the user chooses.
_Avoid_: Origin, food source

**Stash list**:
All **Stashes**, ordered by **Stash priority**.

**Archived batch**:
A **Batch** that has been used up. Correcting old diary entries never puts food back into it.
_Avoid_: Empty batch, zero row

**Removed batch**:
A **Batch** that is gone because its **Stash** or its food was deleted, used up or not. Diary entries keep what they took from it, and nothing changes it again.
_Avoid_: Deleted batch

**Closed batch**:
An **Archived batch** or a **Removed batch**. Diary entries, corrections and moves no longer change it.

**Released batch**:
A **Batch** a diary entry used before its **Stash source** was changed to another one. Later edits of the entry leave it alone.
_Avoid_: Old batch, unlinked batch

**Stash correction**:
A change to the amount left in a **Batch** so that it matches the real food, with a **Correction reason** when it goes down.
_Avoid_: Adjustment

**Correction reason**:
Why the amount left in a **Batch** went down: eaten, thrown away or wrong count. Eaten is stored as a diary entry that takes the food from the **Batch**, the others with the **Stash correction**.

### Assumed eating

**Assumed portion**:
Food from a **Batch** that counts as eaten in a meal because nobody has said otherwise. It becomes an ordinary diary entry after 7 days.
_Avoid_: Planned meal, prediction, default entry

**Use period**:
The time over which a **Batch** is assumed to be eaten, from one meal to a number of days. Its end does not move when food is skipped.
_Avoid_: Shelf life, expiry date

**Suited meal**:
A meal a food may be assumed for, such as breakfast for pancakes. A food without any suits every meal.
_Avoid_: Default meal, meal slot

**Use plan**:
The **Use period** and **Suited meals** of a **Batch**. A **Batch** without one is not assumed eaten.

**Leftover check**:
Saying what is really left of a food, by photo or by hand. What is gone is logged and the rest is assumed for later meals.
_Avoid_: Proof, inventory

**Skip**:
Saying that an **Assumed portion** was not eaten, without saying how much is left.

### Home

**Home card**:
A block on the Home screen, such as the calendar, the stashes or the meals. The user chooses the order.
