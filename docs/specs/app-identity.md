# App Identity

Makes clear which app this is, who is responsible for it, what it is based on and what happens to a person's data.

## Problem Statement

Kcalibi is built on the code of Food You. An app that still looked like Food You would send bug reports and mail to an author who has nothing to do with it, and would not say what happens to a person's data here.

## Solution

Kcalibi is its own app with its own name, app ID and icon. It credits Food You, sends reports and links to this project, and says in the app and in a privacy policy which data leaves the phone.

## User Stories

### Story: Own name and app
As a person who also uses Food You, I want Kcalibi to be a separate app, so that neither replaces the other.
The system SHALL be called Kcalibi with its own icon wherever it shows its own name, and SHALL install next to any version of Food You.

#### Scenario: both apps
- **WHEN** Kcalibi is installed on a phone that has Food You
- **THEN** both apps are there with different names and icons, and Food You keeps its data

#### Scenario: import from Food You
- **WHEN** the user restores a Food You 3 backup
- **THEN** the import works and still calls it Food You 3

### Story: Reports reach this project
As an author of the original app, I want no reports about Kcalibi, so that I do not have to answer for an app I did not make.
The system SHALL send bug reports, ideas and source code links to the issues and the repository of this project. It SHALL NOT offer the original author's email, issues, translation project or releases as its own.

#### Scenario: crash
- **WHEN** the app crashes and the user chooses to report it
- **THEN** the issues of this project open

#### Scenario: failed import
- **WHEN** restoring a backup fails and the user asks for help
- **THEN** only the issues of this project are offered

### Story: Identify itself to food databases
As an operator of a food database, I want to know which app sends requests, so that I contact the right people.
The system SHALL name Kcalibi, its version and this project's repository in its requests.

#### Scenario: product search
- **WHEN** the app searches Open Food Facts
- **THEN** the request names Kcalibi and not Food You

### Story: Credit the original
As an author of the original app, I want to be credited, so that people know whose work the app builds on.
The About screen SHALL say "Based on Food You by Mateusz Maksimowicz", link to Food You and the GPL-3.0 licence, and list its contributors. Donation links SHALL be labelled as support for the original author.

#### Scenario: about
- **WHEN** the user opens About
- **THEN** the credit, both links and the contributors can be reached there

#### Scenario: donation
- **WHEN** the user opens the donation links in the settings
- **THEN** it says that the money goes to the author of Food You

### Story: Say what kind of project it is
As a person deciding whether to trust the app, I want to know how it is made, so that I am not misled.
The About screen SHALL say that Kcalibi is a personal project, mostly written with AI, comes without warranty, and is not connected to or endorsed by the author of Food You.

#### Scenario: about
- **WHEN** the user opens About
- **THEN** the note is visible without opening another screen

### Story: Honest privacy information
As a person who photographs food, I want to know where my data goes, so that I can decide.
The system SHALL say before first use and in the privacy settings that data stays on the device except requests to food databases and, when a photo server is set up, photos and food names, which go to that server and an AI provider. It SHALL link to this project's privacy policy.

#### Scenario: first start
- **WHEN** the user starts the app for the first time
- **THEN** it does not claim that all data stays on the device

#### Scenario: privacy policy
- **WHEN** the user opens the privacy policy
- **THEN** it names Kcalibi and this project, and not the original author, as responsible

### Story: Texts in English and Polish
As a Polish user, I want to read in Polish which app this is and where my data goes, so that I can decide.
The system SHALL show the texts about its name, its origin and privacy in English and Polish, and in English for other languages. The translations of the original's texts SHALL stay.

#### Scenario: German phone
- **WHEN** the app language is German
- **THEN** the original's texts are German and those texts are English

## Implementation Decisions

- The app ID is `io.github.psm8.kcalibi`, which is also the namespace of our own modules. The original's code namespace stays. See ADR-0003.
- Links stay in the one configuration class, so an update of the original can only bring back a wrong link in one place.
- Food databases and the photo server are told the name, version and repository of Kcalibi in the user agent of each request.
- The privacy policy is a page in the repository, and the app links to it there. This project publishes no website.
- The party responsible for the privacy policy is the project with its GitHub issues, without a private name or address.
- When the meaning of a translated text changes, its translations in other languages than English and Polish are removed, so that no language keeps a promise the app does not keep.
- The store texts are short, in English and Polish, without screenshots.
- The README and the repository keep the original copyright line and add one for the changes, with the year they began.
- The icon is a vector with a single-colour version for themed icons. It is the logo inside the app too.
- There is no release workflow, because Kcalibi has no signing key.

## Testing Decisions

- A test finds the original's name, email and website in the app's texts only in the credit, the donation links and the Food You 3 import. It also finds the old address of this repository. It runs on every pull request, because an update of the original can bring such texts back.
- Every link is tested to be a valid address, and the privacy policy the app opens to be a file of this repository.
- Requests to the food databases are tested to carry the name from the configuration.
- Scenes in `walkthroughs/` perform the visible stories in the packaged app in CI.
- Installing next to Food You and restoring a Food You 3 backup are checked by hand, because they need the original app and its data.

## Out of Scope

- Publishing in an app store.
- Moving data from the version 4 test builds of Food You.
- A website.
- Renaming the original's packages. See ADR-0003.

## Further Notes

Accepted limits:

- Files removed from the original conflict with its updates. They are deleted again; they are few and rarely change.
- The app ID cannot change after publishing in a store. The name has to be checked in the EU trademark register before that.
