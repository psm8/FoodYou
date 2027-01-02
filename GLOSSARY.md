# Kcalibi

Kcalibi is a food diary app that makes logging nearly automatic: a few photos a day instead of typing.

## Language

### Photo logging

**Scale photo**:
A picture of food on a scale, from which the food and its weight are read.
_Avoid_: Scan, food photo

**Photo purpose**:
What the weight on a **Scale photo** means: eaten, what's left, thrown away or new food. What's left makes the photo a **Leftover check**.
_Avoid_: Mode

**Example photo**:
A confirmed **Scale photo** kept to recognise the same food later.
_Avoid_: Training data, reference image

**Packaging weight**:
The weight of a food's empty pack, subtracted when the food is weighed in it. Optional.
_Avoid_: Tare

**Ready weight**:
What a whole recipe weighs once cooked, when that differs from its ingredients. Optional.
_Avoid_: Cooked weight, yield

**Usual serving**:
One serving of a recipe as written, logged even when the scale shows slightly more or less.
_Avoid_: Named portion, standard portion

**Recipe portion**:
A weighed amount of a recipe. Logged as whole servings when it is close enough to them, otherwise by its weight.
_Avoid_: Portion size, helping

**Listed food**:
One of up to 50 foods and recipes sent with a **Scale photo**, because the photo most likely shows one of them. Taken from the **Stashes**, food with **Assumed portions** first, then favorites, then the diary. With **Receipt lines** up to 1000 are sent, the user's own products first.
_Avoid_: Known food, candidate

**Loose food**:
Food without a pack or a recipe, such as an apple, that is not a **Listed food**.
_Avoid_: Raw food, unpackaged product

**Loose food match**:
An entry of a food database that fits a **Loose food**. The best one is selected and the others can be chosen.
_Avoid_: Candidate, search result

**Recognition**:
What the **Photo server** reads from a **Scale photo**: the food and its weight. Nothing is logged before the user confirms it.
_Avoid_: Scan result, prediction

**Photo list**:
The **Scale photos** taken together, each with its food and weight. The user confirms them at once. What was eaten is logged for one meal and day.
_Avoid_: Batch, queue

**Photo update**:
What the **Photo server** has to be told about photos it keeps: which food and weight one really shows, or which ones to delete. Also what a **Receipt line** is, by the **Product match** of the user, or that everything about receipts is to be deleted. It waits on the phone until it is delivered.
_Avoid_: Sync, message

**Photo server**:
The server that reads the food and the weight from a **Scale photo** and makes **Name suggestions**. Without its address and key, which the user sets, there is neither.
_Avoid_: AI server, backend

### Stash

**Stash**:
A named place that holds food not eaten yet, such as home or work.
_Avoid_: Inventory, pantry, fridge

**Batch**:
One purchase or preparation of a food in a **Stash**, with the date it was added and the amount left.
_Avoid_: Stash item, stash entry

**Food to add**:
Food about to become a **Batch**: the food, its amount, its **Stash** and its **Use plan**. Filled in by hand, from a **Scale photo** or from a shop receipt. Only known products on a receipt are accepted without the user.
_Avoid_: Assumed item, draft

**Dish**:
A cooked recipe kept in a **Stash** as a **Batch** of its own, separate from its ingredients. Adding it can take them out of the **Stashes**, which logs nothing.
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
Why the amount left in a **Batch** went down: eaten, thrown away, wrong count or used in a **Dish**. Eaten is stored as a **Leftover check**. The others are stored with the **Stash correction**.

### Assumed eating

**Assumed portion**:
Food from a **Batch** that counts as eaten in a meal because nobody has said otherwise. It becomes an ordinary diary entry after 7 days.
_Avoid_: Planned meal, prediction, default entry

**Settled day**:
A day more than 7 days before today. What was assumed for it is logged as diary entries, and from then on only the user changes it: nothing is assumed there again.
_Avoid_: Past day, closed day

**Use period**:
The time over which a **Batch** is assumed to be eaten, from one meal to a number of days. Its end does not move when food is skipped.
_Avoid_: Shelf life, expiry date

**Suited meal**:
A meal a food may be assumed for, such as breakfast for pancakes. A food without any suits every meal.
_Avoid_: Default meal, meal slot

**Use plan**:
The **Use period** and **Suited meals** of a **Batch**. Every **Batch** has one.

**Assumed batch**:
A **Batch** together with its **Use plans** and **Skips**, from which its **Assumed portions** are calculated.

**Chosen plan**:
The **Use period** and **Suited meals** the user last chose for a food, or only one of them. The next purchase of it uses them again.
_Avoid_: Default plan, food settings

**Eating habits**:
What the user chose once for all later purchases: the **Chosen plans** and the **Other food meal**.
_Avoid_: Preferences

**Other food meal**:
The all-day meal, such as Snacks, that all food without **Suited meals** is assumed for. When none is chosen, such food goes to the meals by time of day.
_Avoid_: Default meal

**Leftover check**:
Saying what is really left of a food, by photo or by hand. What is gone is logged, or only taken out when it was thrown away, and the rest is assumed for later meals.
_Avoid_: Proof, inventory

**Skip**:
Saying that an **Assumed portion** was not eaten, without saying how much is left.

**Day's food**:
The logged food and the **Assumed portions** of one profile on one day. Whatever adds up a day uses both.
_Avoid_: Diary entries, daily log

### Home

**Daily goal**:
The calories a profile wants to stay under each day. A change counts from the day it is made, so earlier days keep the goal they had.
_Avoid_: Limit, target

**Current meal**:
The meal of today whose time window contains the time of day, or else the nearest one.
_Avoid_: Active meal, next meal

**Home card**:
A block on the Home screen, such as the calendar, the stashes or the meals. The user chooses the order.

### Shop receipts

**Shop connection**:
The user's login to a shop's loyalty account, from which the app downloads **Receipts**. It is kept on the phone.
_Avoid_: Integration, linked account

**Shop problem**:
Why **Receipts** of a connected shop are missing: the login expired, there is no connection, or the shop does not work, also when its newest **Receipt** is an **Unreadable receipt**. Home says it until a download works again.
_Avoid_: Sync error

**Receipt**:
One purchase in a connected shop, as the shop's loyalty account shows it.
_Avoid_: Bill, transaction, order

**Missing receipt**:
A **Receipt** that the shop listed but did not send. The app asks for it again at each check.
_Avoid_: Skipped receipt, lost receipt

**Offered receipt**:
A **Receipt** from before the shop was connected that the app asks the user about: those of the last 7 days, or without any the latest one, whose food then counts as bought on the day of the answer. It stays offered until the user answers, and is offered only once.
_Avoid_: Suggested receipt, import

**Unconfirmed line**:
A **Receipt line** whose food was found but is not added before the user confirms it, because they chose to be asked. A **Receipt** with any is an unconfirmed receipt.
_Avoid_: Waiting line, pending line

**Unreadable receipt**:
A **Receipt** in a form the app does not know, also when only its date is. It is kept as the shop sent it and read again after an update of the app.
_Avoid_: Broken receipt, failed receipt

**Receipt line**:
One product on a **Receipt**, with its printed name, amount and price. Discounts and bottle deposits are not lines.
_Avoid_: Item, position

**Line outcome**:
What became of a **Receipt line**: its food was added, or the reason why not.
_Avoid_: Line status, result

**Line not looked up**:
A **Receipt line** whose barcode the app still has to look up: it is doing so, Open Food Facts is not allowed, or it tries again later. It does not need the user, unlike an **Unmatched line**.
_Avoid_: Waiting line, pending line

**Shop product**:
What a **Receipt line** is a purchase of, told by its barcode. Without a public barcode it is told by the shop and the shop's own number for it, or else by the shop and the printed name.
_Avoid_: Item, SKU

**Product match**:
What the user or a barcode said a **Shop product** is: a food with its pack size, or not food. The next purchase of the product uses it again.
_Avoid_: Mapping, link

**Unmatched line**:
A **Receipt line** without a **Product match**. It counts no calories until the user matches it.
_Avoid_: Unknown item, pending line

**Not mine**:
Said of a **Receipt line** that was bought for someone else. Its food is not in a **Stash**, and the next purchase of the product starts the same way.
_Avoid_: Excluded, skipped

**Name suggestion**:
What the **Photo server** thinks an **Unmatched line** is: a food, only its written-out name, or not food. It can be unsure. Nothing is added before the user confirms it.
_Avoid_: Recognition, guess
