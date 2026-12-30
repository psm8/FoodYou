# Design

## Context

Adding food already takes the day of purchase and a fixed batch ID, so a receipt can be added late and repeated safely. The app finds foods by barcode in Open Food Facts and has a server for photos that the user can set up. Biedronka's private interface returns a barcode for most products. Lidl's Polish receipts have had only Lidl's own article number since spring 2026.

## Implementation Decisions

- The phone downloads receipts, not the server. See ADR-0004
- Rules and downloads live in our own module. See ADR-0003
- Each shop is one adapter that logs in, lists receipts and turns them into the same receipt lines. Everything after that knows no shop, so files or photos can be added as another source.
- The shop's login page opens inside the app, which catches the redirect to the shop's own app and exchanges it for a token. The new token is stored before anything else happens, because the old one is no longer valid.
- Biedronka rejects old app versions and names the version it wants. The adapter takes it from the answer and repeats the request once.
- Receipts are read from the interface that has barcodes, not from Biedronka's official file, which has none.
- The downloaded receipt is stored unchanged on the phone, so that a corrected reader can read it again.
- A product match belongs to a barcode, or to a shop and its product number when there is no real barcode. Very short codes and codes starting with 2 are numbers of the shop.
- A product match holds the food and the weight of one piece. For weighed goods the weight on the receipt is used.
- Correcting a public food from a line opens the form for own products, filled in with its name, brand, barcode, pack size and nutrition facts. Food of that line already in the stash is replaced as long as nothing of it was logged.
- Barcodes not among the own products are looked up one after another within the limit of Open Food Facts, 15 a minute. Until then a line shows that it is being looked up. A line whose lookup failed for lack of a connection is tried again later.
- A barcode that finds a food without calories or pack size leaves the line unmatched, with that food preselected.
- The batch ID is fixed for each receipt line before saving. All lines of a receipt that can be added are stored in one write.
- Use periods and suited meals work as for food added by hand. A big purchase of a new food asks how long it lasts, on the receipt, and counts in one meal until answered.
- Marking a line as not mine corrects its batch to zero as a wrong count, which logs nothing. Taking it back adds a new batch.
- Discounts change no amounts. Bottle deposits and bags are left out where the shop marks them. A returned product is not taken out of the stash.
- A receipt more than 7 days old that arrives late is added for its day, so it becomes diary entries at once.
- Receipts offered after connecting are remembered as offered, so those not chosen are never added later.
- The app asks a shop only when it is opened, at most every 5 minutes, or when the user asks. It only reads, and never touches coupons.
- The existing server address and key are used for suggestions. The request holds the unmatched lines and the name, brand, pack size and barcode of all the user's own products, plus public foods they have in a stash, as favourites or in recent diary entries. That is text of a few kilobytes, so the limit is 1000 foods, last used first.
- Matches wait on the phone until they are delivered, like photo confirmations.

## Testing Decisions

- The test with real accounts comes first. On the owner's phone, login, a token refresh the next day and the download of 10 Biedronka receipts have to work. At least 70% of their food lines have to lead by barcode to a food with calories. If not, the owner decides whether matching by hand is still worth it.
  - Result on 2026-12-30: 59 of 71 food lines (83%) found a food with calories.
- Readers are tested against receipts of each shop with names, card and shop details replaced. The sum of the lines and discounts has to equal the total of the receipt.
- Each shop adapter is tested against a fake server, including an expired login, a rejected app version and an unknown answer.
- Rules for matching and adding are tested with plain data, each also run twice.
- One device test covers the flow: a receipt arrives, known food counts, one line is matched and one is marked as not mine.

## Risks / Trade-offs

- [A shop changes or blocks its private interface] → Home says so, food can be added by hand, and stored receipts are not lost.
- [The shop's terms do not mention such use, and it could close the account] → The owner accepts this. The app reads rarely and only the user's own receipts.
- [Bot protection rejects the login page inside the app] → The test shows it first.
- [Barcodes find too few foods] → Each product is matched once by hand. The test measures it: one household's barcodes covered 56% of its spending.
- [Matching is a chore in the first weeks] → Only new products ask, and the server suggests. Lines can wait.
- [The day shows too little while lines wait] → Home shows how many are missing.
- [Food added by hand before the receipt arrives counts twice] → Accepted for now. Receipts usually arrive within minutes, and a line can be marked as not mine.
- [Food for the whole household counts as the user's] → Accepted: the worst case is the default.
