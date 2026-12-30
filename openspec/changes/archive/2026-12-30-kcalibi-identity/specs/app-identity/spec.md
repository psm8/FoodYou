## Purpose
Makes clear which app this is, who is responsible for it, what it is based on and what happens to a person's data.

## ADDED Requirements

### Requirement: Own name and app
As a person who also uses Food You, I want Kcalibi to be a separate app, so that neither replaces the other.
The system SHALL be called Kcalibi with its own icon wherever it shows its own name, and SHALL install next to any version of Food You.

#### Scenario: both apps
- **WHEN** Kcalibi is installed on a phone that has Food You
- **THEN** both apps are there with different names and icons, and Food You keeps its data

#### Scenario: import from Food You
- **WHEN** the user restores a Food You 3 backup
- **THEN** the import works and still calls it Food You 3

### Requirement: Reports reach this project
As an author of the original app, I want no reports about Kcalibi, so that I do not have to answer for an app I did not make.
The system SHALL send bug reports, ideas and source code links to the issues and the repository of this project. It SHALL NOT offer the original author's email, issues, translation project or releases as its own.

#### Scenario: crash
- **WHEN** the app crashes and the user chooses to report it
- **THEN** the issues of this project open

#### Scenario: failed import
- **WHEN** restoring a backup fails and the user asks for help
- **THEN** only the issues of this project are offered

### Requirement: Identify itself to food databases
As an operator of a food database, I want to know which app sends requests, so that I contact the right people.
The system SHALL name Kcalibi, its version and this project's repository in its requests.

#### Scenario: product search
- **WHEN** the app searches Open Food Facts
- **THEN** the request names Kcalibi and not Food You

### Requirement: Credit the original
As an author of the original app, I want to be credited, so that people know whose work the app builds on.
The About screen SHALL say "Based on Food You by Mateusz Maksimowicz", link to Food You and the GPL-3.0 licence, and list its contributors. Donation links SHALL be labelled as support for the original author.

#### Scenario: about
- **WHEN** the user opens About
- **THEN** the credit, both links and the contributors can be reached there

#### Scenario: donation
- **WHEN** the user opens the donation links in the settings
- **THEN** it says that the money goes to the author of Food You

### Requirement: Say what kind of project it is
As a person deciding whether to trust the app, I want to know how it is made, so that I am not misled.
The About screen SHALL say that Kcalibi is a personal project, mostly written with AI, comes without warranty, and is not connected to or endorsed by the author of Food You.

#### Scenario: about
- **WHEN** the user opens About
- **THEN** the note is visible without opening another screen

### Requirement: Honest privacy information
As a person who photographs food, I want to know where my data goes, so that I can decide.
The system SHALL say before first use and in the privacy settings that data stays on the device except requests to food databases and, when a photo server is set up, photos and food names, which go to that server and an AI provider. It SHALL link to this project's privacy policy.

#### Scenario: first start
- **WHEN** the user starts the app for the first time
- **THEN** it does not claim that all data stays on the device

#### Scenario: privacy policy
- **WHEN** the user opens the privacy policy
- **THEN** it names Kcalibi and this project, and not the original author, as responsible

### Requirement: Texts in English and Polish
As a Polish user, I want to read in Polish which app this is and where my data goes, so that I can decide.
The system SHALL show the texts about its name, its origin and privacy in English and Polish, and in English for other languages. The translations of the original's texts SHALL stay.

#### Scenario: German phone
- **WHEN** the app language is German
- **THEN** the original's texts are German and those texts are English
