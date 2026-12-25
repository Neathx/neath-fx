# Neath FX

An Android currency converter where every currency is its own banknote. It starts on **THB to CAD** and handles about 160 currencies, online or off.

| App | Light | Widget |
| --- | --- | --- |
| ![Neath FX in the Graphite theme](docs/app-dark.png) | ![Neath FX in the light theme](docs/app-light.png) | ![The widget on a home screen](docs/widget.png) |

## The app
- **Two banknotes and a keypad.** Type on either note and the other converts live. Each note's engraving is generated from its currency code, so no two currencies look alike.
- **Sums.** Type `350 + 120 × 2` and it converts the total.
- **Tip, split and card fee.** Work out a restaurant bill per person, or include your card's foreign transaction fee.
- **30-day chart.** Drag along the line to see the rate on any day.
- **Recent pairs** along the top, once you've used more than one.

## The widget
- **Tap the notes to count cash.** Each tap adds that note to the total. The notes match the ones people carry, for example 20 to 1,000 baht. The ⊗ button starts again.
- Tap the big note to open the app on that amount.
- Resizes from 2×1 up to full width.

## Themes
Graphite, Midnight and Light, for both the app and the widget. *Follow phone* switches with your phone's dark mode.

## Offline
Rates are saved on the phone, so any pair works without a connection. They refresh when they're more than 3 hours old.

## Install
Every push to `main` builds the app. Open **Releases** on your phone, download `NeathFX.apk` and open it. You may need to allow installs from your browser. New builds install over the old one. Needs Android 8.0 or newer.

To build it yourself, open the folder in Android Studio and press **Run**.

## Code
- `Fx.kt`: rates, history, settings and number formatting
- `Notes.kt`: ink colours, denominations and the engraving
- `Skin.kt`: theme colours
- `Sum.kt`: what you're typing, including sums
- `CalculatorActivity.kt`, `NoteView.kt`, `RateChart.kt`, `Sheet.kt`: the app's screen
- `FxWidgetProvider.kt`: the widget

The app has no third-party libraries. Pushing any branch other than `main` runs it on an emulator and saves screenshots to the `screenshots` branch.

## Credits
- Rates: [ExchangeRate-API](https://www.exchangerate-api.com)
- History: [Frankfurter](https://frankfurter.dev)
- Flags: [flag-icons](https://github.com/lipis/flag-icons) by Panayiotis Lipiridis (MIT)
- Typeface: [Archivo](https://github.com/Omnibus-Type/Archivo) (SIL Open Font License, in `licenses/`)
