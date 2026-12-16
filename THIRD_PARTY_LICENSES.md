# Third-party licenses and data sources: Pot of Greed Manager (Desktop)

The project's own code is under the [MIT License](LICENSE). This file lists what it depends on and where its data and
media come from. It is information, not legal advice.

Dependencies come from `pom.xml` (direct dependencies). Each license was read from the library's official source
repository, at the version tag when one exists, otherwise on the default branch.

Contents: [1. Runtime dependencies](#1-runtime-dependencies-bundled-in-the-runnable-jar) · [2. Test-only](#2-test-only-dependencies-not-shipped) · [3. Build plugins](#3-build-plugins-not-shipped) · [4. Optional Python packages](#4-optional-python-packages) · [5. Data sources](#5-data-sources) · [6. Sounds and images](#6-sounds-and-images-bundled-in-the-application)

## 1. Runtime dependencies (bundled in the runnable JAR)

`mvn package` builds a single JAR (maven-shade-plugin) that contains all of these. Each keeps its own license.

| Library                                                                                         | Version  | Link                                     | License (SPDX)                                                                     | Obligations                                                                                                                                                                          |
|-------------------------------------------------------------------------------------------------|----------|------------------------------------------|------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| org.json `json`                                                                                 | 20240303 | https://github.com/stleary/JSON-java     | Public domain (the `LICENSE` at tag `20240303` reads "Public Domain."; no SPDX id) | None.                                                                                                                                                                                |
| OpenJFX `javafx-controls`, `javafx-fxml`, `javafx-media` (and `javafx-base`, `javafx-graphics`) | 23.0.1   | https://github.com/openjdk/jfx           | `GPL-2.0-only WITH Classpath-exception-2.0`                                        | Keep the license text and notices when redistributing. The Classpath exception allows linking from code under another license. Changes to JavaFX itself must be published as source. |
| jsoup                                                                                           | 1.18.3   | https://github.com/jhy/jsoup             | `MIT`                                                                              | Keep the copyright and license notice.                                                                                                                                               |
| Selenium `selenium-chrome-driver`, `selenium-support`                                           | 4.43.0   | https://github.com/SeleniumHQ/selenium   | `Apache-2.0`                                                                       | Keep the license and the project's `NOTICE` text; state changes to modified files.                                                                                                   |
| ControlsFX                                                                                      | 11.2.1   | https://github.com/controlsfx/controlsfx | `BSD-3-Clause`                                                                     | Keep the copyright notice, conditions and disclaimer; do not use the project's name to endorse a product.                                                                            |
| SLF4J `slf4j-api`                                                                               | 1.7.36   | https://github.com/qos-ch/slf4j          | `MIT`                                                                              | Keep the copyright and license notice.                                                                                                                                               |
| Logback `logback-classic` and `logback-core`                                                    | 1.2.13   | https://github.com/qos-ch/logback        | `EPL-1.0 OR LGPL-2.1-only` (dual). **Used here under the EPL-1.0.**                | Keep the license text. Changes to Logback's own files must be published under the EPL-1.0. This project's code is not affected.                                                      |

## 2. Test-only dependencies (not shipped)

| Library                                            | Version   | Link                                 | License (SPDX)                                        |
|----------------------------------------------------|-----------|--------------------------------------|-------------------------------------------------------|
| JUnit Jupiter (`junit-jupiter`, `-api`, `-engine`) | `RELEASE` | https://github.com/junit-team/junit5 | `EPL-2.0`                                             |
| Mockito `mockito-core`                             | `RELEASE` | https://github.com/mockito/mockito   | `MIT`                                                 |
| TestFX `testfx-core`, `testfx-junit5`              | 4.0.18    | https://github.com/TestFX/TestFX     | `EUPL-1.1` (or later, as stated in its `LICENSE.txt`) |

## 3. Build plugins (not shipped)

| Plugin                | Version | Link                                           | License (SPDX) |
|-----------------------|---------|------------------------------------------------|----------------|
| maven-shade-plugin    | 3.5.2   | https://github.com/apache/maven-shade-plugin   | `Apache-2.0`   |
| maven-surefire-plugin | 3.2.5   | https://github.com/apache/maven-surefire       | `Apache-2.0`   |
| javafx-maven-plugin   | 0.0.8   | https://github.com/openjfx/javafx-maven-plugin | `Apache-2.0`   |

## 4. Optional Python packages

Installed by the user with `pip install -r python/requirements.txt`; not redistributed by this project.

| Package       | Used by                  | Link                                         | License (SPDX)                                                                                                     |
|---------------|--------------------------|----------------------------------------------|--------------------------------------------------------------------------------------------------------------------|
| seleniumbase  | `cardmarket_bridge.py`   | https://github.com/seleniumbase/SeleniumBase | `MIT`                                                                                                              |
| rapidocr      | `card_scanner_bridge.py` | https://github.com/RapidAI/RapidOCR          | `Apache-2.0`. Its models are converted from [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) (`Apache-2.0`). |
| opencv-python | `card_scanner_bridge.py` | https://github.com/opencv/opencv             | `Apache-2.0`                                                                                                       |

## 5. Data sources

Nothing from these sources is stored in the repository. They are downloaded or loaded at run time, for the user's own
use. Users are responsible for following each site's terms of use.

| Source                                                               | Used for                                                                        | Terms / usage rules                                                                                                                        |
|----------------------------------------------------------------------|---------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| YGOPRODeck: https://db.ygoprodeck.com, https://images.ygoprodeck.com | Card database, archetypes, Konami-ID lookups, card images                       | [API guide](https://ygoprodeck.com/api-guide/): store data and images locally instead of hotlinking; rate limit of 20 requests per second. |
| YGOResources: https://db.ygoresources.com                            | Card-name indexes (EN, FR, JA), print-code indexes                              | https://db.ygoresources.com                                                                                                                |
| MDPro3: https://code.moenext.com/sherry_chaos/MDPro3                 | `cards_Lite.json` data file                                                     | https://code.moenext.com/sherry_chaos/MDPro3                                                                                               |
| UltraJeux: https://www.ultrajeux.com                                 | Shop's Collection price lookup                                                  | https://www.ultrajeux.com                                                                                                                  |
| CardMarket: https://www.cardmarket.com                               | Shop's Collection price lookup, through a browser window driven by SeleniumBase | [General Terms and Conditions](https://www.cardmarket.com/en/Policies/GeneralTermsAndConditions)                                           |

Card names, card text and card artwork belong to their respective rights holders. Yu-Gi-Oh! is not a trademark of this
project.

## 6. Sounds and images bundled in the application

All in `src/main/resources/`. The Yu-Gi-Oh! material belongs to its respective owners and is used for fan,
non-commercial purposes.

| File                                                       | Origin                                                                                 |
|------------------------------------------------------------|----------------------------------------------------------------------------------------|
| `placeholder.jpg`                                          | Image of the Yu-Gi-Oh! card back (Konami). Shown as the default picture of every card. |
| `PotOfGreedLaugh.mp3`                                      | Single sound effect recorded from the game Yu-Gi-Oh! Master Duel.                      |
| `Millennium.mp3`                                           | Single sound effect extracted from a video of the Yu-Gi-Oh! anime.                     |
| `icon_deck.png`                                            | Icon of the official Yu-Gi-Oh! card database website.                                  |
| `LevelIcon.png`, `RankIcon.png`                            | Taken from a Yu-Gi-Oh! wiki.                                                           |
| `icon_box.png`, `icon_collection.png`, `icon_category.png` | Generic file, folder and box icons taken from Google Images.                           |
| `WokOfGreedSpirit*.jpg` (application logo)                 | Made with AI, using images of Yu-Gi-Oh! cards as a basis.                              |
