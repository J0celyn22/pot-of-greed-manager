# Pot of Greed Manager (Desktop)

A desktop application for managing a **physical Yu-Gi-Oh! card collection**: track what you own, define the decks and
theme collections you want to build, and compute what is still missing.

> Unofficial fan project. Not affiliated with, endorsed by, or sponsored by Konami or any Yu-Gi-Oh! rights holder.
> See [Disclaimer](#disclaimer).

<!-- Add screenshots under docs/screenshots/ and keep or rename the paths below. -->
![My Collection tab](docs/screenshots/my-collection.png)
![Decks and Collections tab](docs/screenshots/decks-and-collections.png)
![OuicheList tab](docs/screenshots/ouichelist.png)

## What it does

The core model has three parts:

- **My Collection** is what you **own**.
- **Decks and Collections** are **target lists**: what you want to have.
- **OuicheList** is computed from the two above: every card wanted by your Decks and Collections, with the ones you
  already own hideable.

The window has six tabs:

| Tab                   | Purpose                                                                                                                                         |
|-----------------------|-------------------------------------------------------------------------------------------------------------------------------------------------|
| My Collection         | Boxes, sub-boxes and card groups of the cards you own.                                                                                          |
| Decks and Collections | Theme collections and standalone decks, as target lists.                                                                                        |
| OuicheList            | The computed wish-list. Saved as `OuicheList.txt` (detailed) and `OuicheListCompact.txt` (cards to get only). HTML pages can also be generated. |
| Archetypes            | Read-only archetype card lists, with a "Generate Archetype Lists" action.                                                                       |
| Friend's Collection   | Compare your OuicheList with a friend's collection file and list what they have that you need.                                                  |
| Shop's Collection     | Price-capped lookup of your OuicheList cards on UltraJeux and CardMarket.                                                                       |

Every tab shares one layout: a navigation menu on the left, the working tree in the middle, and a searchable, filterable
list of all cards in the database on the right.

Also available:

- An optional **camera card scanner** (see [Optional Python features](#optional-python-features)).
- Explicit saving: nothing is saved automatically. You save with the Save button or Ctrl+S, and the app asks about
  unsaved changes when closing.

The interface is in English.

## Companion phone app

An Android app reads the file this application
writes: [pot-of-greed-manager-android](https://github.com/J0celyn22/pot-of-greed-manager-android).

- The Desktop writes `OuicheListCompact.txt` when you save the OuicheList. You copy it to the phone yourself; the phone
  imports it. Data only goes from the Desktop to the phone.
- The Desktop exports **no card pack**. The phone builds its own card database from the same public sources.
- The former button **"OuicheList mobile"** and its JSON export no longer exist: `OuicheListCompact.txt` is the only
  file the phone reads.

## Requirements

- **JDK 21** (`maven.compiler.source/target` is 21 in `pom.xml`).
- **Maven 3.x**.
- Internet access, to download the card-data files (see [Data sources](#data-sources)).
- Optional: Python and Google Chrome for the CardMarket lookup, Python and a webcam for the card scanner.

JavaFX 23.0.1 is pulled in by Maven. Its native parts depend on the operating system, so **build on the OS you intend to
run on**.

## Build and run

From the IDE: open the project in IntelliJ IDEA as a Maven project and run the class `Main.Main`.

With Maven:

```powershell
mvn javafx:run
```

Build a runnable JAR (it bundles all runtime dependencies) and run it:

```powershell
mvn -Dmaven.test.skip=true package
java -jar target/PotOfGreedManager-1.0-SNAPSHOT.jar
```

On macOS/Linux, `./run.command` does the same (it builds the JAR first if it is missing).

## Tests

```powershell
mvn test
```

Network tests are tagged `@Tag("integration")` and are **excluded by default**: they make real HTTP calls to external
hosts. To run them, remove the `<excludedGroups>` line from the `maven-surefire-plugin` configuration in `pom.xml`, then
run:

```powershell
mvn test -Dgroups=integration
```

`junit-jupiter` and `mockito-core` are declared with the version `RELEASE`, so a fresh build resolves the latest
versions.

## Data files and folders

Two folders are created **next to the folder containing the compiled classes or the JAR**. For a normal build, that is
the project root, since the JAR is in `target/`.

| Folder      | Content                                                                         |
|-------------|---------------------------------------------------------------------------------|
| `Database/` | Card-data files downloaded from the sources below.                              |
| `Output/`   | Files the app generates: HTML pages, `Output/Lists/`, shop-lookup result files. |

Collection, deck and OuicheList files use plain-text formats documented in `docs/spec/` (`my-collection.md`,
`decks-and-collections.md`, `ouichelist.md`).

## Data sources

The repository contains no card database and no card artwork. The app downloads them at run time into `Database/`.
Source addresses are in `src/main/resources/addresses.json`.

| Source         | Used for                                                                   | Link                                                             |
|----------------|----------------------------------------------------------------------------|------------------------------------------------------------------|
| YGOPRODeck API | Card database (`cardinfo.php`), archetypes, Konami-ID lookups, card images | https://db.ygoprodeck.com/api/v7 · https://images.ygoprodeck.com |
| YGOResources   | Card-name indexes (EN, FR, JA) and print-code indexes                      | https://db.ygoresources.com                                      |
| MDPro3         | `cards_Lite.json` data file                                                | https://code.moenext.com/sherry_chaos/MDPro3                     |
| UltraJeux      | Shop's Collection lookup                                                   | https://www.ultrajeux.com                                        |
| CardMarket     | Shop's Collection lookup                                                   | https://www.cardmarket.com                                       |

Each source has its own terms of use; users are responsible for following them. YGOPRODeck's usage rules (store data and
images locally, request rate limit) are in its [API guide](https://ygoprodeck.com/api-guide/).

## Optional Python features

Two features use Python helper scripts in `python/`, started by the Java application. Python must be available as
`python` on the PATH.

```powershell
pip install -r python/requirements.txt
```

| Feature           | Script                   | Packages                    | Also needs    |
|-------------------|--------------------------|-----------------------------|---------------|
| CardMarket lookup | `cardmarket_bridge.py`   | `seleniumbase`              | Google Chrome |
| Camera scanner    | `card_scanner_bridge.py` | `opencv-python`, `rapidocr` | A webcam      |

## Project status

Work in progress, developed by one person. The behavior of each tab is written down in `docs/spec/`; some known defects
are listed there. This README describes the current state only.

## Reporting an issue

Open an issue at https://github.com/J0celyn22/pot-of-greed-manager/issues. Please include your OS, your Java version,
the steps to reproduce, and the relevant part of the log. Do not attach personal collection files unless you are happy
to share them.

## License

The code is released under the [MIT License](LICENSE). Third-party components keep their own licenses:
see [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

## Credits

Built
with [OpenJFX](https://openjfx.io/), [ControlsFX](https://github.com/controlsfx/controlsfx), [jsoup](https://jsoup.org/), [Selenium](https://www.selenium.dev/), [org.json](https://github.com/stleary/JSON-java), [SLF4J](https://www.slf4j.org/)
and [Logback](https://logback.qos.ch/). The optional Python helpers
use [SeleniumBase](https://github.com/seleniumbase/SeleniumBase), [OpenCV](https://opencv.org/)
and [RapidOCR](https://github.com/RapidAI/RapidOCR).

Card data and images come from [YGOPRODeck](https://ygoprodeck.com/) and [YGOResources](https://db.ygoresources.com).

Origins of the sounds and images bundled in the application are listed
in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md#6-sounds-and-images-bundled-in-the-application). Full list of
libraries, versions and licenses: [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

## Disclaimer

Pot of Greed Manager is an unofficial, non-commercial fan project. It is not affiliated with, endorsed by, or sponsored
by Konami. Yu-Gi-Oh! and the related names, card names, card text, card artwork, card back, sounds and images are
trademarks and/or copyrighted works of their respective owners, and are used here for fan, non-commercial purposes.

The repository contains no card database and no card artwork. These are downloaded at run time from the third-party
sources listed above, for the user's own use. The image of the card back, used as the default picture of every card, is
Konami's.
