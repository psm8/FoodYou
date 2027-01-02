# The phone downloads shop receipts, not the server

Shops offer no public way to read a customer's receipts, so the app uses the private interfaces of their loyalty apps. The phone logs in, keeps the login and downloads the receipts. The server never sees the login. It only helps to find out what an unknown product is.

The user has to log in on the phone anyway, the app has to work without a server, and a shop's bot protection is likelier to reject a data centre than a phone.

## Considered options

- The server downloads the receipts: easier to write and fix in Java, and it could run at night. But every user would need a server that holds the login to their shop account, and it was not known whether Biedronka accepts requests from AWS.
- A finished service such as BudgetStack: it has no documented interface and depends on the same private interfaces.

## Consequences

- A change by a shop needs a new version of the app, not only of the server.
- A shop replaces the login's token at each use, so only one device can hold a connection.
- Receipts arrive when the app is opened, not in the background.
