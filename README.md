[![F-Droid](https://img.shields.io/f-droid/v/com.maksimowiczm.foodyou?color=b4eb12&label=F-Droid&logo=fdroid&logoColor=1f78d2)](https://f-droid.org/en/packages/com.maksimowiczm.foodyou)
[![GitHub release (latest by date)](https://img.shields.io/github/v/release/maksimowiczm/FoodYou?color=black&label=Stable&logo=github)](https://github.com/maksimowiczm/FoodYou/releases/latest/)
[![GitHub all releases](https://img.shields.io/github/downloads/maksimowiczm/FoodYou/total?label=Downloads&logo=github)](https://github.com/maksimowiczm/FoodYou/releases/)
[![GitHub Repo stars](https://img.shields.io/github/stars/maksimowiczm/FoodYou?style=flat&logo=data%3Aimage%2Fsvg%2Bxml%3Bbase64%2CPD94bWwgdmVyc2lvbj0iMS4wIiBlbmNvZGluZz0idXRmLTgiPz4KPHN2ZyBoZWlnaHQ9IjI0IiB2aWV3Qm94PSIwIC05NjAgOTYwIDk2MCIgd2lkdGg9IjI0IiB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciPgogIDxwYXRoIGQ9Im0zNTQtMjQ3IDEyNi03NiAxMjYgNzctMzMtMTQ0IDExMS05Ni0xNDYtMTMtNTgtMTM2LTU4IDEzNS0xNDYgMTMgMTExIDk3LTMzIDE0M1pNMjMzLTgwbDY1LTI4MUw4MC01NTBsMjg4LTI1IDExMi0yNjUgMTEyIDI2NSAyODggMjUtMjE4IDE4OSA2NSAyODEtMjQ3LTE0OUwyMzMtODBabTI0Ny0zNTBaIiBzdHlsZT0iZmlsbDogcmdiKDI0NSwgMjI3LCA2Nik7Ii8%2BCjwvc3ZnPg%3D%3D&color=%23f8e444)](https://github.com/maksimowiczm/FoodYou/stargazers)

<div align="center">
  <img src="./metadata/en-US/images/featureGraphic.png" alt="Food You feature graphic" />
</div>

A food diary that takes a few photos a day instead of an hour of typing.

This is a modified fork of [Food You](https://github.com/maksimowiczm/FoodYou) by Mateusz
Maksimowicz. The badges, downloads and screenshots below are for the original app.

## Installation

<div align="center">

[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="Get it on F-Droid" height="75">](https://f-droid.org/packages/com.maksimowiczm.foodyou)
[<img src="https://s1.ax1x.com/2023/01/12/pSu1a36.png" alt="Download from GitHub" height="75">](https://github.com/maksimowiczm/FoodYou/releases)

</div>

SHA-256 hash of signing certificate:
`cd74b0aedd8ead8184063a65909d639a8c885cf6465829690a9be83a8904bdea`

The above signature is also valid for the F-Droid, thanks
to [reproducible builds](https://f-droid.org/docs/Reproducible_Builds/)

## Screenshots

<div align="center">
  <img src="metadata/en-US/images/phoneScreenshots/1.png" width="32%" alt="Modular home screen" />
  <img src="metadata/en-US/images/phoneScreenshots/2.png" width="32%" alt="Food database" />
  <img src="metadata/en-US/images/phoneScreenshots/4.png" width="32%" alt="Recipe creation" />
</div>

## Goals

Logging food by hand can take over an hour a day. This fork aims to make it nearly automatic:

1. Put the food on a scale and take a photo.
2. The app recognizes the food and reads the weight.
3. It logs the meal and subtracts it from your stash, the food you have at home.

If you forget a photo, you correct the stash to match the fridge.

None of this is in version 4 yet. The stash comes first, then photos. Features are judged by how much
logging time they save.

## Contributing

- **Star the project** — the easiest way to support the app if you find it useful
- **Translate the app** — help improve accessibility
  via [Crowdin](https://crowdin.com/project/food-you)
- **Report bugs or suggest features** — open an issue
  on [GitHub](https://github.com/maksimowiczm/FoodYou/issues)

Not every feature request will be implemented. As with all contributions, suggestions are evaluated
based on their usefulness, simplicity, and fit with the project's goals.

## Sponsor

If you find app useful, you can support its development. Sponsorship is entirely optional and helps
make continued development possible, but sponsorship does not buy influence over the project or
guarantee that a requested feature will be added.

- [Support on Ko-fi](https://ko-fi.com/maksimowiczm)
- **BTC** `bc1qml4g4jwt6mqq2tsk9u7udhwysmjfknx68taln2`
- **Monero**
  `41eXqs6zg8PFQ8Fec3iyYcVA3rFHc7wgj9hLRuiVh2FtbE2q2TGoCbhSmVX5R76SmYPpSM2VR7qmD4SQ4YMZCEFK6DGGWfB`

## Contact

- [maksimowicz.dev@gmail.com](mailto:maksimowicz.dev@gmail.com?subject=Food%20You)
- https://discord.gg/MuF6VZjufn

## Similar open-source apps

If you are exploring alternatives, these are worth checking out:

- [OpenNutriTracker](https://github.com/simonoppowa/OpenNutriTracker)
- [Energize](https://codeberg.org/epinez/Energize)
- [FitBook](https://github.com/brandonp2412/FitBook)
- [Waistline](https://github.com/davidhealey/waistline)

## License

```
Copyright (C) 2024-2026 Mateusz Maksimowicz

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
```