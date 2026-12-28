<p align="center"><img src="docs/icon.png" width="128" alt="App icon: a fan of printed lottery receipts"></p>

<h1 align="center">Bolões</h1>

<p align="center">A small iPhone app to keep the games of your lottery pools and check them against the draw.</p>

<p align="center">
  <img src="docs/home.png" width="200" alt="The stack of bolões">
  <img src="docs/bolao.png" width="200" alt="One bolão, open as a receipt">
  <img src="docs/slip.png" width="200" alt="The play slip for a new game">
  <img src="docs/check.png" width="200" alt="The 3D printer showing a winning result">
</p>

A *bolão* is a group of people who play the lottery together. In the app, each one is a printed receipt with its games on it. The interface is in Brazilian Portuguese.

## What it does

- **Bolões:** create, rename or tear up a bolão. Tearing one up can be undone.
- **Games:** 6 to 20 numbers from 1 to 60, marked by hand on a play slip or filled in at random (*surpresinha*). Swipe across a game to strike it out.
- **Cost and odds:** the receipt adds up what the games cost, and the slip shows the chance of hitting all six.
- **Check:** mark the six drawn numbers and a 3D thermal printer goes through every game, from the worst to the best. Games with more than six numbers list every prize they win.

You type in the draw yourself. The app has no accounts and never goes online: everything stays in one file on the phone.

## Running it

You need Xcode 27.3 or later and iOS 27.3 or later.

1. Open `boloes.xcodeproj`.
2. To run on your own iPhone, choose your team and a bundle ID of your own under Signing & Capabilities.
3. Run the `boloes` scheme.

To try the app with sample games, add `-demo YES` to the scheme's launch arguments. This works in debug builds only and uses a temporary file, so your own games are not touched.

## How it is built

SwiftUI, with Metal for the printer. There are no third-party packages.

| Folder | What is in it |
| --- | --- |
| `boloes/Model` | Games, odds, prizes, and the JSON file they are saved in |
| `boloes/Screens` | Home, the open bolão, the play slip and the check |
| `boloes/Paper` | The receipt and the artwork printed on it |
| `boloes/Printer` | The 3D printer: geometry, shaders, paper and animation |
| `boloes/Support` | Colours, type, sound, haptics and gestures |

Home, the open bolão and the slip share a single stage, `RootView`, instead of being pushed as separate screens. That is what lets a receipt travel between the stack and its open state, and follow your finger on the way back.

The price of a simple bet is a constant, `Lottery.simpleBet` in `boloes/Model/Bolao.swift`. Change it there if the price changes.

## Good to know

This is a personal record, not a betting app. It does not place bets, and it is not affiliated with any lottery operator. Keep your original ticket and confirm results with the official source.

## License

[MIT](LICENSE). The bundled fonts, Archivo, Jost and VT323, are under the SIL Open Font License; their license texts are in `boloes/Fonts`.
