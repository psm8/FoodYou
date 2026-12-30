# Proposal

## Why

The app still presents itself as Food You, so its users would send bug reports and mail to an author who has nothing to do with it, and would read a privacy promise it no longer keeps. It becomes Kcalibi: its own app that says clearly what it is based on.

## What Changes

- **BREAKING** The app is called Kcalibi, has the app ID `io.github.psm8.kcalibi` and its own icon. It installs next to Food You and starts empty.
- Bug reports, ideas and the source code link lead to this project. The email buttons and the link to the original translation project are removed.
- The About screen and the README credit Food You and Mateusz Maksimowicz, with a link, the licence and the contributors.
- Both say that this is a personal project, mostly written with AI, and not connected to the original author.
- Donation links stay, labelled as support for the original author.
- A new privacy policy names this project, and the promise that all data stays on the device is replaced by what really happens.
- The README, the store texts and the repository page describe Kcalibi.
- The repository is renamed to `psm8/kcalibi`.

Not included: publishing in an app store, moving data from the version 4 test builds of Food You, a website, new screenshots, and renaming the original's packages (ADR-0003).

## Capabilities

### New Capabilities
- `app-identity`: what the app is called, where it sends people, whom it credits and what it says about their data

### Modified Capabilities

None.

## Impact

- Android app settings, launcher icon, About, Settings, onboarding, crash screen, language and backup screens.
- Food databases see requests from Kcalibi instead of Food You.
- README, store texts, privacy policy, issue templates, and the workflows for the original's website and releases.
- The rename changes the repository name in the agent instructions and in the `foodyou-server` plan.
