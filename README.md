# Kcalibi

A food diary for Android that aims to take a few photos a day instead of an hour of typing.

Based on [Food You](https://github.com/maksimowiczm/FoodYou) by Mateusz Maksimowicz.
Kcalibi is a changed version of it, developed separately since April 2026.

This is a personal project, mostly written with AI. It comes without warranty and is not connected to
or endorsed by the author of Food You.

## What it does

- Keeps a food diary with calories, macronutrients, vitamins and minerals.
- Finds food in Open Food Facts, USDA FoodData Central and the Swiss Food Composition Database.
- Lets you add your own products and recipes.
- Keeps stashes: the food you have at home or at work. Food you log is subtracted from them.

## Goals

Logging food by hand can take over an hour a day. Kcalibi aims to make it nearly automatic:

1. Put the food on a scale and take a photo.
2. The app recognizes the food and reads the weight.
3. It logs the meal and subtracts it from your stash.

If you forget a photo, you correct the stash to match the fridge.

The stash works. Logging from photos is in progress. Features are judged by how much logging time they
save.

## Installation

There are no releases yet. To build the app you need JDK 21 and the Android SDK:

```
./gradlew :androidApp:assembleDebug
```

The APK is written to `androidApp/build/outputs/apk/debug/`. Kcalibi installs next to Food You and
starts empty.

## Bugs and ideas

Open an [issue](https://github.com/psm8/kcalibi/issues) in this repository. Please do not report
problems with Kcalibi to the author of Food You.

## Support the author of Food You

Kcalibi takes no donations. These addresses belong to Mateusz Maksimowicz, the author of Food You:

- [Ko-fi](https://ko-fi.com/maksimowiczm)
- **BTC** `bc1qml4g4jwt6mqq2tsk9u7udhwysmjfknx68taln2`
- **Monero**
  `41eXqs6zg8PFQ8Fec3iyYcVA3rFHc7wgj9hLRuiVh2FtbE2q2TGoCbhSmVX5R76SmYPpSM2VR7qmD4SQ4YMZCEFK6DGGWfB`

## Similar open-source apps

- [OpenNutriTracker](https://github.com/simonoppowa/OpenNutriTracker)
- [Energize](https://codeberg.org/epinez/Energize)
- [FitBook](https://github.com/brandonp2412/FitBook)
- [Waistline](https://github.com/davidhealey/waistline)

## License

The launcher icon is by [Icons8](https://icons8.com/).

```
Copyright (C) 2024-2026 Mateusz Maksimowicz
Copyright (C) 2026 psm8 (changes)

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
```
