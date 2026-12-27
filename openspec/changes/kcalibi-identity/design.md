# Design

## Context

Food You is licensed under GPL-3.0. It allows a changed and renamed version, which must keep the copyright and licence notices, say that it was changed and when, and offer its source code. Most links are in one configuration class, but the author's name, the donation links and the crash screen have their own places.

## Implementation Decisions

- The app ID is `io.github.psm8.kcalibi`. Only the ID changes; the original's code namespace stays. See ADR-0003
- Our own modules use the namespace `io.github.psm8.kcalibi`.
- Links stay in the one configuration class, so an update of the original can only bring back a wrong link in one place. A test fails when it contains the original's addresses, except in the credit.
- Until the repository is renamed, links use its current address. GitHub redirects the old one afterwards.
- The privacy policy is a page in the repository, and the app links to it there. The original's website sources and their workflow are removed, because this project publishes no website.
- The privacy text of the photo work is kept and changed to name this project. The responsible party is given as the project with its GitHub issues, without a private name or address.
- When the meaning of a translated text changes, its old translations are removed, so that no language keeps the old promise.
- The original's store texts in all languages are replaced by short English and Polish ones. The original's screenshots and feature graphic are removed and not replaced yet.
- The README and the repository keep the original copyright line and add one for the changes, with the year they began.
- The release workflow is removed until there is a signing key for Kcalibi.
- The icon is chosen by the owner from at least three drawn options. It is a vector, has a single-colour version for themed icons, and replaces the logo inside the app too.
- The repository is renamed last, when no agent is running. The agent instructions, the bootstrap script and the server plan are changed in the same step.

## Testing Decisions

- The link test and a test that every link is a valid address run in the fast tests.
- A search over the finished app's texts for the original's name, email and website finds only the credit, the donation links and the Food You 3 import.
- By hand, once: install next to Food You, open every link, and see the icon in light, dark and themed style.

## Risks / Trade-offs

- [An update of the original brings back its texts or links] → The link test and the text search run on every pull request.
- [Removed files conflict with updates of the original] → Resolved by deleting them again; they are few and rarely change.
- [The name conflicts with a trademark] → A web and store search found no use. The EU register is checked before publishing in a store.
- [The app ID cannot change after publishing] → Decided before the first release.
