## Purpose
Fills the stash from the receipts in a shop's loyalty account, so that buying food is enough to have it counted.

## ADDED Requirements

### Requirement: Connect a shop
As a person who scans a loyalty card, I want to connect my shop account once, so that my receipts arrive by themselves.
The system SHALL let the user log in to Biedronka and Lidl on the shop's own login page and SHALL keep the login only on the phone, encrypted. It SHALL NOT store the password. The user SHALL be able to disconnect a shop, which deletes the login and keeps the food already added.

#### Scenario: Biedronka is connected
- **WHEN** the user logs in with a phone number and the code from the text message
- **THEN** Biedronka is shown as connected and no further login is needed for the next receipts

#### Scenario: shop is disconnected
- **WHEN** the user disconnects Lidl
- **THEN** its login is deleted, no more receipts are downloaded and the stash is unchanged

### Requirement: Get new receipts
As a person back from the shop, I want the receipt to be there, so that I add nothing by hand.
The system SHALL look for new receipts of all connected shops when the app is opened and when the user asks for it. Each receipt SHALL be used once.

#### Scenario: opened after shopping
- **WHEN** the shop has a new receipt and the user opens the app
- **THEN** the receipt is downloaded and Home says what was added

#### Scenario: downloaded twice
- **WHEN** the shop returns a receipt the app already has
- **THEN** nothing is added again

### Requirement: Add known products
As a person who buys the same food every week, I want it added without questions, so that shopping needs no logging.
The system SHALL add each line with a product match to the first stash as food bought on the day of the receipt. When a barcode leads to a food with calories and a pack size, that SHALL become its product match. A match by name alone SHALL NOT be used without the user.

#### Scenario: known yoghurt
- **WHEN** a receipt has 2 pieces of a yoghurt matched to a 400 g pack
- **THEN** 800 g of it is in the stash and counts as assumed eaten

#### Scenario: weighed food
- **WHEN** a receipt has 0.62 kg of bananas that were matched before
- **THEN** 620 g of bananas is in the stash

#### Scenario: Lidl product seen for the first time
- **WHEN** a Lidl line has no barcode and no product match
- **THEN** it waits to be matched and nothing is added

### Requirement: Put my own products first
As a person who corrected wrong values, I want my own products used, so that the mistakes of public databases stay out.
The system SHALL look for a barcode among the user's own products before any public database. An own product with that barcode SHALL replace a match that a barcode made, but not one the user chose. From a line the user SHALL be able to make an own product, filled in from the public food.

#### Scenario: own version of a yoghurt
- **WHEN** an own product and Open Food Facts both have the barcode on the receipt
- **THEN** the own product is added

#### Scenario: wrong protein
- **WHEN** the user corrects the protein of a public food from the receipt and saves it
- **THEN** an own product with that barcode is created, and this line and later receipts use it

### Requirement: Match a product once
As a person with a new product on the receipt, I want to say once what it is, so that I am never asked again.
The system SHALL show on Home how many lines wait to be matched, and count no calories for them. The user SHALL be able to choose a food, enter a missing pack size or say that it is not food. The choice SHALL apply to all waiting and later lines of that product and be changeable.

#### Scenario: matched by hand
- **WHEN** the user matches "JogNatTyp400" to a natural yoghurt with 400 g
- **THEN** it is added for the day it was bought, and the next one is added without asking

#### Scenario: washing powder
- **WHEN** the user says that a product is not food
- **THEN** its lines stop waiting, now and on later receipts

#### Scenario: wrong match
- **WHEN** the user changes the food of a product match
- **THEN** later receipts use the new food and food already added stays as it is

### Requirement: Leave out what is not mine
As a person who also shops for others, I want to leave their food out in one tap, so that only mine counts.
The system SHALL show the lines of a receipt with what became of each. Marking a line as not mine SHALL take its food out of the stash without logging it. Lines of that product SHALL start as not mine on later receipts, until the user says otherwise. Food already logged in the diary SHALL stay there.

#### Scenario: food for a friend
- **WHEN** the user marks added crisps as not mine
- **THEN** they leave the stash and today's calories, and the next crisps of that kind are not added

#### Scenario: mine this time
- **WHEN** a line starts as not mine and the user takes it back
- **THEN** its food is added, and later ones are added too

### Requirement: Ask before adding
As a person who often shops for others, I want to check each receipt first, so that nothing wrong is counted.
The system SHALL offer a setting, off by default, that adds nothing from a new receipt until the user confirms it. The lines SHALL be ticked, except those whose product was last not mine.

#### Scenario: mixed groceries
- **WHEN** the setting is on and the user unticks 3 of 12 lines and confirms
- **THEN** 9 are added, and the other 3 products start unticked next time

### Requirement: Start with recent receipts
As a person trying the app, I want to use a receipt I already have, so that I see how it works without going to the shop.
After a shop is connected, the system SHALL offer its receipts of the last 7 days, all ticked, and count their food from the day it was bought. When there are none, it SHALL offer the latest receipt, counted as bought today. Older receipts and those not chosen SHALL NOT be added.

#### Scenario: shopped 3 days ago
- **WHEN** the user connects Biedronka and confirms a receipt from 3 days ago
- **THEN** its known food counts from that day on

#### Scenario: last shopping was a month ago
- **WHEN** the latest receipt is a month old and the user confirms it
- **THEN** its known food counts from today on

### Requirement: Say when a shop stops working
As a person who relies on receipts, I want to know when none arrive, so that I do not trust an empty day.
The system SHALL say on Home when receipts of a shop cannot be downloaded, and whether logging in again can help. Everything else SHALL keep working. A receipt it cannot read SHALL be kept and read again after an update of the app.

#### Scenario: login expired
- **WHEN** the shop no longer accepts the login
- **THEN** Home asks the user to log in again, and missed receipts arrive after that

#### Scenario: shop changed its interface
- **WHEN** the shop answers in a form the app does not know
- **THEN** Home says that the shop does not work at the moment

### Requirement: Suggest what a line is
As a person looking at "JogNatTyp400", I want a good suggestion, so that matching takes one tap.
When a server is set up, the system SHALL ask it about unmatched lines and preselect its suggestion, own products first. Nothing SHALL be added before the user confirms. Calories SHALL come from a food database, the user's own foods or a printed label. Calories the AI guesses SHALL be shown as a suggestion and SHALL NOT count until the user accepts them. Without the server the user SHALL be able to search as usual.

#### Scenario: suggestion fits
- **WHEN** the server suggests a natural yoghurt with 400 g and the user confirms
- **THEN** the product is matched to it

#### Scenario: no server
- **WHEN** no server is set up or it does not answer
- **THEN** the line can be matched by searching

### Requirement: Teach the server
As a person who corrects a suggestion, I want the server to learn from it, so that the next one is better.
The system SHALL send each match the user makes to the server, and repeat this later when it fails. It SHALL send only the shop, the printed name, the product number or barcode, amount, price, date and the match. The settings SHALL say so, and SHALL offer to delete everything the server stored about receipts.

#### Scenario: matched without a connection
- **WHEN** the user matches a line without a connection
- **THEN** the match works at once on the phone and is sent when the connection returns
