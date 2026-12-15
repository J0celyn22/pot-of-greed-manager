# Pot of Greed Manager (Desktop)

A desktop application for managing a **physical Yu-Gi-Oh! card collection**: track what you own, define the decks and
theme collections you want to build, and compute what is still missing.

> Unofficial fan project. Not affiliated with, endorsed by, or sponsored by Konami or any Yu-Gi-Oh! rights holder.
> See [Disclaimer](#disclaimer).

<!-- TODO: add screenshots under docs/screenshots/ and keep or rename the paths below. -->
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

- An optional **camera card scanner** (needs Python extras, see [Optional Python features](#optional-python-features)).
- Nothing is saved automatically: you save explicitly (Save button or Ctrl+S) and the app asks about unsaved changes
  when closing.

The interface is currently in English.

## Companion phone app

An Android app reads the file this application writes. The phone side lives
in [pot-of-greed-manager-android](https://github.com/J0celyn22/pot-of-greed-manager-android).

- The Desktop writes `OuicheListCompact.txt` when you save the OuicheList. The phone imports it by hand (manual file
  transfer, Desktop to phone only).
- The Desktop exports **no card pack**. The phone builds its own card database from the same public sources the Desktop
  uses.
- A button named **"OuicheList mobile"** and its JSON export still exist. They are **temporary** and will be removed
  together once the phone correctly imports `OuicheListCompact.txt`. Prefer the compact file.

## Requirements

- **JDK 21.** `pom.xml` sets `maven.compiler.source/target` to 21. (Some project notes say Java 17; the build file is
  the reference.)
- **Maven 3.x.**
- Internet access the first time, to download the card-data files (see [Data sources](#data-sources)).
- Optional: Python and Chrome for the CardMarket lookup and the camera scanner.

JavaFX 23.0.1 is pulled in by Maven. Its native parts depend on the operating system, so **build on the OS you intend to
run on**.

## Build and run

These commands were read from `pom.xml` and `run.command`. They were **not executed** while writing this README.

Run from the IDE: open the project in IntelliJ IDEA as a Maven project and run the class `Main.Main`.

Run with Maven:

```powershell
mvn javafx:run
```

Build a runnable fat JAR (it bundles all runtime dependencies), then run it:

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
hosts. To run them, remove the `<excludedGroups>` line from the `maven-surefire-plugin` configuration in `pom.xml` and
run `mvn test -Dgroups=integration`. (Not executed here.)

`junit-jupiter` and `mockito-core` are declared with the version `RELEASE`, so a fresh build may resolve newer versions
than a previous one.

## Data files and folders

Two folders are created **next to the folder that contains the compiled classes or the JAR** (for a normal build, at the
project root, since the JAR sits in `target/`):

| Folder      | Content                                                                                    |
|-------------|--------------------------------------------------------------------------------------------|
| `Database/` | Card-data files downloaded from the sources below.                                         |
| `Output/`   | Files the app generates: HTML pages, `Output/Lists/`, shop-lookup result files, and so on. |

Collection, deck and OuicheList files use plain-text formats documented in `docs/spec/` (see `my-collection.md`,
`decks-and-collections.md`, `ouichelist.md`).

## Data sources

The app does not ship card data or card images; it downloads them. Source addresses are listed in
`src/main/resources/addresses.json`.

| Source         | Used for                                                                   | Link                                                             |
|----------------|----------------------------------------------------------------------------|------------------------------------------------------------------|
| YGOPRODeck API | Card database (`cardinfo.php`), archetypes, Konami-ID lookups, card images | https://db.ygoprodeck.com/api/v7 · https://images.ygoprodeck.com |
| YGOResources   | Card-name indexes (EN, FR, JA) and print-code indexes                      | https://db.ygoresources.com                                      |
| MDPro3         | `cards_Lite.json`                                                          | https://code.moenext.com/sherry_chaos/MDPro3                     |
| UltraJeux      | Shop's Collection lookup (page scraping)                                   | https://www.ultrajeux.com                                        |
| CardMarket     | Shop's Collection lookup (page scraping through a browser)                 | https://www.cardmarket.com                                       |

Please follow each site's own terms of use. In particular, YGOPRODeck asks users to download and store data and images
locally rather than hotlinking them, and publishes a rate limit; see its [API guide](https://ygoprodeck.com/api-guide/).

## Optional Python features

Two features use small Python helper scripts in `python/`, started by the Java application:

| Feature           | Script                   | Python packages             | Also needs                                    |
|-------------------|--------------------------|-----------------------------|-----------------------------------------------|
| CardMarket lookup | `cardmarket_bridge.py`   | `seleniumbase`              | Python as `python` on the PATH, Google Chrome |
| Camera scanner    | `card_scanner_bridge.py` | `opencv-python`, `rapidocr` | Python as `python` on the PATH, a webcam      |

Error messages mention `python/requirements.txt`, which is **not in the repository yet**. Install the packages above by
hand with `pip`.

## Project status

Work in progress, developed by one person. The behavior of each tab is being written down in `docs/spec/`; the
specification is still a draft in places, and some known defects are listed there. This README describes the current
state only.

## Reporting an issue

Open an issue at https://github.com/J0celyn22/pot-of-greed-manager/issues. Please include your OS, your Java version,
the steps to reproduce, and the relevant part of the log. Do not attach personal collection files unless you are happy
to share them.

## License

**Not chosen yet.** Until a license file is added, the code is not licensed for reuse.
See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) for the licenses of what this project depends on.

## Credits

Built with, among
others: [OpenJFX](https://openjfx.io/), [ControlsFX](https://github.com/controlsfx/controlsfx), [jsoup](https://jsoup.org/), [Selenium](https://www.selenium.dev/), [org.json](https://github.com/stleary/JSON-java), [SLF4J](https://www.slf4j.org/)
and [Logback](https://logback.qos.ch/). Optional Python helpers
use [SeleniumBase](https://github.com/seleniumbase/SeleniumBase), [OpenCV](https://opencv.org/)
and [RapidOCR](https://github.com/RapidAI/RapidOCR).

Card data and images come from [YGOPRODeck](https://ygoprodeck.com/) and [YGOResources](https://db.ygoresources.com).

Full list, versions and licenses: [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

## Disclaimer

Pot of Greed Manager is an unofficial, non-commercial fan project. It is not affiliated with, endorsed by, or sponsored
by Konami. Yu-Gi-Oh! and the related names, card names, card text and card artwork are trademarks and/or copyrighted
works of their respective owners.

This repository does not contain a card database or card artwork; these are downloaded at run time from the third-party
sources listed above, for the user's own use. The one exception is a placeholder image of a card back, which is Konami's
artwork and is listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) pending a decision.
