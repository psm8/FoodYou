# Proposal

## Why

Assumed eating only needs to know what was bought, but every purchase still has to be added by hand. Shops already keep the receipts of customers who scan their loyalty card, so the app can fill the stash from them by itself.

## What Changes

- A test with the owner's accounts comes first and decides whether the rest is built.
- The user connects Biedronka or Lidl once by logging in. New receipts are downloaded when the app is opened.
- Products the app knows go straight into the stash and count as assumed eaten. A product is known when its barcode leads to a food with calories and a pack size, or when the user matched it before.
- The user's own products always come before public databases, whose values are often wrong. A public food can be corrected from the receipt, which makes it an own product.
- Other lines wait on Home until the user matches them once.
- One tap marks a line as not mine, and the app remembers it. A setting asks before anything is added, for people who shop for others.
- After connecting a shop, the receipts of the last 7 days can be added right away.
- With the server set up, unknown lines come with suggestions, and the server learns from every match. Without it, everything else works.

Not included: other shops, importing receipt files, photos of paper receipts, sharing one product between people, downloading in the background, warning about food that was already added by hand, an AI model on the phone, and prices or budgets.

## Capabilities

### New Capabilities
- `shop-receipts`: connecting shops, turning receipts into stash food, and matching products

### Modified Capabilities

None.

## Impact

- Builds on the finished `assumed-eating` change.
- The rules go into our own module, and new screens and a Home card into the app. See ADR-0003.
- Uses private interfaces of Biedronka and Lidl, which can change or be blocked at any time.
- Login and download code is ported from open source projects under the MIT licence, whose notices are kept.
- Suggestions need the `receipt-names` change in the server's repository.
