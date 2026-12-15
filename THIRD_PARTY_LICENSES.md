# Third-party licenses and data sources: Pot of Greed Manager (Desktop)

**This document is information, not legal advice.** It was prepared on 2026-12-15 from `pom.xml` and the source tree at
the `master` snapshot of that day.

**How it was checked.** Dependencies were taken from `pom.xml` (direct dependencies only). Each license was read from
the library's **official source repository** (links below). Where the repository has a tag for the version used, the tag
was read; otherwise the default branch was read, and the row says so. Maven Central POM pages were not reachable from
the working environment. Anything that could not be verified is marked **not verified**.

Contents: [1. Runtime dependencies](#1-runtime-dependencies-bundled-in-the-fat-jar) · [2. Test-only](#2-test-only-dependencies-not-shipped) · [3. Build plugins](#3-build-plugins) · [4. Optional Python packages](#4-optional-python-packages-not-in-the-repository) · [5. Data sources and their terms](#5-data-sources-and-their-terms) · [6. Third-party files in the repository](#6-third-party-files-committed-in-this-repository) · [7. Points for the owner to decide](#7-points-flagged-for-the-owners-decision)

## 1. Runtime dependencies (bundled in the fat JAR)

`mvn package` builds a single JAR with the maven-shade-plugin that **contains all of these**. Sharing that JAR means
redistributing them.

| Library                                                                                                      | Version (pom) | Link                                     | License (SPDX)                                                                               | What it asks of you                                                                                                                                                                                                                                                                                                    |
|--------------------------------------------------------------------------------------------------------------|---------------|------------------------------------------|----------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| org.json `json`                                                                                              | 20240303      | https://github.com/stleary/JSON-java     | Public domain (the `LICENSE` file at tag `20240303` reads only "Public Domain."; no SPDX id) | Nothing.                                                                                                                                                                                                                                                                                                               |
| OpenJFX `javafx-controls`, `javafx-fxml`, `javafx-media` (and transitively `javafx-base`, `javafx-graphics`) | 23.0.1        | https://github.com/openjdk/jfx           | `GPL-2.0-only WITH Classpath-exception-2.0` (read on `master`, not on the 23.0.1 tag)        | Keep the license text and notices when redistributing. The Classpath exception lets you link JavaFX from code under another license. Modifying JavaFX itself would bring GPL source obligations for those modifications. JavaFX also bundles other third-party components (see its `legal/` folder): **not reviewed**. |
| jsoup                                                                                                        | 1.18.3        | https://github.com/jhy/jsoup             | `MIT` (tag `jsoup-1.18.3`)                                                                   | Keep the copyright and license notice.                                                                                                                                                                                                                                                                                 |
| Selenium `selenium-chrome-driver`, `selenium-support`                                                        | 4.43.0        | https://github.com/SeleniumHQ/selenium   | `Apache-2.0` (read on `trunk`; a `NOTICE` file exists there)                                 | Keep the license, and the `NOTICE` text when redistributing; state changes to modified files.                                                                                                                                                                                                                          |
| ControlsFX                                                                                                   | 11.2.1        | https://github.com/controlsfx/controlsfx | `BSD-3-Clause` (tag `11.2.1`)                                                                | Keep the copyright notice, conditions and disclaimer; do not use the project's name to endorse your product.                                                                                                                                                                                                           |
| SLF4J `slf4j-api`                                                                                            | 1.7.36        | https://github.com/qos-ch/slf4j          | `MIT` (tag `v_1.7.36`)                                                                       | Keep the copyright and license notice.                                                                                                                                                                                                                                                                                 |
| Logback `logback-classic` (and its `logback-core`)                                                           | 1.2.13        | https://github.com/qos-ch/logback        | `EPL-1.0 OR LGPL-2.1-only`, dual, **the licensee chooses** (tag `v_1.2.13`)                  | See flag D1.                                                                                                                                                                                                                                                                                                           |

## 2. Test-only dependencies (not shipped)

Declared with `test` scope; they are not inside the fat JAR.

| Library                                            | Version (pom)        | Link                                 | License (SPDX)                                            | Note         |
|----------------------------------------------------|----------------------|--------------------------------------|-----------------------------------------------------------|--------------|
| JUnit Jupiter (`junit-jupiter`, `-api`, `-engine`) | `RELEASE` (unpinned) | https://github.com/junit-team/junit5 | `EPL-2.0` (read on `main`)                                |              |
| Mockito `mockito-core`                             | `RELEASE` (unpinned) | https://github.com/mockito/mockito   | `MIT` (read on `main`)                                    |              |
| TestFX `testfx-core`, `testfx-junit5`              | 4.0.18               | https://github.com/TestFX/TestFX     | `EUPL-1.1` or later (header of `LICENSE.txt` on `master`) | See flag D3. |

## 3. Build plugins

`maven-shade-plugin` 3.5.2, `maven-surefire-plugin` 3.2.5, `javafx-maven-plugin` 0.0.8. They are build tools and do not
end up in the application. Their licenses were **not verified** here.

## 4. Optional Python packages (not in the repository)

Not declared anywhere in the repository (no `requirements.txt` yet). Versions below are the latest on PyPI on the check
date, not versions you tested with.

| Package       | Used by                  | PyPI / source                                                                         | License                                                   | Note                                                                                                       |
|---------------|--------------------------|---------------------------------------------------------------------------------------|-----------------------------------------------------------|------------------------------------------------------------------------------------------------------------|
| seleniumbase  | `cardmarket_bridge.py`   | https://pypi.org/project/seleniumbase/ · https://github.com/seleniumbase/SeleniumBase | `MIT` (PyPI metadata and repository `LICENSE`)            | It installs further packages at run time (for example PyAutoGUI, `BSD` per PyPI). Not reviewed one by one. |
| rapidocr      | `card_scanner_bridge.py` | https://pypi.org/project/rapidocr/ · https://github.com/RapidAI/RapidOCR              | `Apache-2.0` (PyPI metadata and repository `LICENSE`)     | The OCR models it downloads have their own terms: **not verified**.                                        |
| opencv-python | `card_scanner_bridge.py` | https://pypi.org/project/opencv-python/ · https://github.com/opencv/opencv            | `Apache-2.0` (PyPI classifier; OpenCV `LICENSE` on `4.x`) | The wheels bundle other native libraries: **not reviewed**.                                                |

Users install these themselves, so the project does not redistribute them.

## 5. Data sources and their terms

The code downloads data from the hosts below (addresses in `src/main/resources/addresses.json` and in the scraping
classes). **Nothing is judged here**: for each source, the relevant clause or the reason it is missing is given, with a
link.

| Source                                                        | What the code does                                                                                                                                                                                                                                                    | Terms found                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
|---------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **YGOPRODeck** (`db.ygoprodeck.com`, `images.ygoprodeck.com`) | Downloads `cardinfo.php`, `archetypes.php`, per-card lookups and card images.                                                                                                                                                                                         | API guide, https://ygoprodeck.com/api-guide/. It says not to continually hotlink images and to download and re-host them, otherwise the IP may be blacklisted. It asks that all data pulled from the API be downloaded and stored locally. It sets a rate limit of 20 requests per second, with a one-hour block when exceeded. I found **no request throttling** in `FileFetcher` (not a full audit of every download path).                                                            |
| **YGOResources** (`db.ygoresources.com`)                      | Downloads name indexes (`en`, `fr`, `ja`) and print-code indexes.                                                                                                                                                                                                     | **No terms of use or data license found** by search. Please check the site yourself: https://db.ygoresources.com                                                                                                                                                                                                                                                                                                                                                                         |
| **MDPro3** (`code.moenext.com`)                               | Fetches `cards_Lite.json` (referenced in `addresses.json`, `FileFetcher` and tests).                                                                                                                                                                                  | **Not verified**: the repository's license was not retrievable. Check https://code.moenext.com/sherry_chaos/MDPro3                                                                                                                                                                                                                                                                                                                                                                       |
| **CardMarket** (`www.cardmarket.com`)                         | Loads pages through the Python sidecar `cardmarket_bridge.py`, a SeleniumBase "UC Mode" browser. The project's own spec describes a visible Chrome window, a random delay of 0.5 to 5 s before each page, and a dialog asking you to pass a Cloudflare check by hand. | The General Terms and Conditions are at https://www.cardmarket.com/en/Policies/GeneralTermsAndConditions. The site **blocked automated fetching**, so only a search excerpt of section 9 "API use" was read: the API may only be used for managing your own content, and use of the API and transfer of data for any other purpose is prohibited. **I could not read the rest of the terms**, so I do not know whether another clause covers non-API automated access. Please read them. |
| **UltraJeux** (`www.ultrajeux.com`)                           | Scrapes search pages with jsoup, with a price cap hard-coded in the URL.                                                                                                                                                                                              | **Terms of use not found** by search. Please check https://www.ultrajeux.com yourself.                                                                                                                                                                                                                                                                                                                                                                                                   |

Card names, card text and card artwork belong to their respective rights holders. The repository contains **no card
database file, no card-artwork image and no `.ydk`/`.ytc` file** (checked). It **does** contain one image of a real card
back that carries the Konami and Yu-Gi-Oh! logos (`placeholder.jpg`), and other assets of unstated origin: see
section 6.

## 6. Third-party files committed in this repository

| Path                                                                                                                            | What it is                                                                                                                                                                          | Concern                                                                                                                                                                                                                      |
|---------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `src/main/java/Lib/*.jar`                                                                                                       | `javafx.base`, `controls`, `fxml`, `graphics`, `media`, `swing`, `web`, `javafx-swt` (version 23.0.1 per `javafx.properties`) and `json-20240303.jar`. Not referenced by `pom.xml`. | The repository redistributes these binaries. JavaFX is GPL-2.0 with the Classpath exception; its license text and notices must travel with it. `javafx.web` contains further components under other licenses (not reviewed). |
| `dependencies.rar` (about 70 MB)                                                                                                | A RAR archive. **Contents not inspected.** It looks like a Maven dependency bundle.                                                                                                 | If it holds Maven artifacts, the repository redistributes many libraries (possibly including the test-only ones) with their license obligations.                                                                             |
| `src/main/resources/Millennium.mp3`, `PotOfGreedLaugh.mp3`                                                                      | Two sound files.                                                                                                                                                                    | **Origin not stated** anywhere in the repository.                                                                                                                                                                            |
| `src/main/resources/placeholder.jpg`                                                                                            | A scan or photo of the **back of a real Yu-Gi-Oh! card**, showing the KONAMI logo and the Yu-Gi-Oh! logo (viewed directly).                                                         | This is Konami-owned artwork and trademarks, redistributed in the repository. No permission is recorded.                                                                                                                     |
| `src/main/resources/LevelIcon.png`, `RankIcon.png`, `WokOfGreedSpirit*.jpg`, `icon_*.png`, `LM-*.png`, `camera.png`, `Icon.png` | Icons and images.                                                                                                                                                                   | **Origin not stated.** `WokOfGreedSpirit.jpg` looks like original or generated artwork; `LevelIcon`/`RankIcon` look like game-style symbols (not opened individually). I could not tell who made them.                       |

## 7. Points flagged for the owner's decision

These are things that may constrain how the project can be licensed or distributed, or that need a source checked. None
is decided here.

**D1. Logback is dual-licensed (`EPL-1.0 OR LGPL-2.1-only`).** You may pick either. With the LGPL, a recipient must be
able to replace the library with a modified version; a shaded fat JAR makes that harder. With the EPL-1.0, obligations
only concern changes you make to Logback's own files, and your code is unaffected. Declaring "used under the EPL-1.0" in
your notices keeps this simple.

**D2. OpenJFX (GPL-2.0 with the Classpath exception).** This is the common arrangement for JavaFX applications: your own
code is not forced to be GPL. The obligations are to ship the license text and notices, and to publish the source of any
change you make to JavaFX itself.

**D3. TestFX is under the EUPL, a copyleft license.** It is test-only and not in the shipped JAR, so it does not affect
your app's license. It matters only if you redistribute a bundle that contains it (see `dependencies.rar` in D5).

**D4. `RELEASE` versions.** `junit-jupiter`, `junit-jupiter-api`, `junit-jupiter-engine` and `mockito-core` are
unpinned, so the exact versions (and licenses) can change between builds. Pinning them also makes an offline dependency
bundle reproducible.

**D5. Binaries in the repository.** `src/main/java/Lib/*.jar` and `dependencies.rar` mean the repository itself
redistributes third-party code. Removing them from the repository (and from its history if you care) would avoid this;
that is your call.

**D6. Konami content and asset origin.** The claim "no card data or images are redistributed" is **true for card data
and card artwork, but not fully true for the repository**: `placeholder.jpg` is an image of a real card back with the
Konami and Yu-Gi-Oh! logos. The two MP3 files and the game-style icons have no stated origin either; if any came from
the anime, the games or the cards, it may not be redistributable. Replacing `placeholder.jpg` with a neutral image of
your own is the usual way out; that is your call.

**D7. Scraping and terms of use.** CardMarket (see section 5), UltraJeux and YGOResources need your reading of their
terms. The CardMarket path uses a browser-automation mode designed to get past bot detection, and the Cloudflare check
is completed by hand. YGOPRODeck's guide asks for local storage of images and sets a rate limit that the downloader does
not appear to enforce.

**D8. Java version mismatch.** `pom.xml` targets Java 21; project notes say Java 17. The README follows `pom.xml`.

**D9. Missing `python/requirements.txt`.** Error messages point to it, and the specification says one file will be added
with pinned versions later.
