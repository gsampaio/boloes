<p align="center"><img src="docs/icon.png" width="128" alt="A fan of printed lottery receipts"></p>

<h1 align="center">Bolões</h1>

<p align="center">Keep your lottery pools on Android or iPhone and check every game against a draw.</p>

A *bolão* is a group of people who play the lottery together. Each group gets a receipt. Tap the blank paper to start a new one, give it a name of up to 22 characters, then tap **Novo jogo** to mark a slip. The interface is in Brazilian Portuguese.

## Android

<p align="center">
  <img src="docs/android/home.png" width="200" alt="Android receipt stack">
  <img src="docs/android/bolao.png" width="200" alt="Ten games on the Amigos receipt">
  <img src="docs/android/slip.png" width="200" alt="An Android play slip with seven numbers marked">
  <img src="docs/android/check.png" width="200" alt="A Quina printed by the OpenGL ES printer">
</p>

## iPhone

<p align="center">
  <img src="docs/home.png" width="200" alt="iPhone receipt stack">
  <img src="docs/bolao.png" width="200" alt="Ten games on the Amigos receipt">
  <img src="docs/slip.png" width="200" alt="An iPhone play slip with seven numbers marked">
  <img src="docs/check.png" width="200" alt="A Quina printed by the Metal printer">
</p>

## Using the app

- Open a pool and choose **… → Minhas cotas**. Enter your shares and the total number of shares. The stack and open receipt show your percentage between the date and time only when both counts are valid. Without both counts, a winning receipt shows the pool’s prize instead of a personal estimate.
- After checking the draw, open a winning receipt to see **Meu prêmio**. When the six numbers match Caixa's latest result, the app adds the published payouts for every winning combination in the saved games, applies your fraction and rounds to the nearest cent. Check the contest and the original ticket. The app checks every pool against the same draw.
- In **Minhas cotas**, you can enter the entire pool's prize manually. The amount overrides the estimate for that pool until you clear it or change the draw. With no checked draw the calculator only simulates a payout. The receipt's **TOTAL** remains the cost of all bets.
- Mark 6 to 20 numbers from 1 to 60, or choose a size under **Surpresinha** for a random game. The slip shows the odds of hitting all six. **Guardar** prints the game and updates the total.
- Tap **Novo jogo → Vários jogos** to paste one game per line. Separate numbers with spaces or hyphens. Blank lines are ignored. Correct any invalid or duplicate game before saving the list. **Desfazer** removes the whole batch.
- Tap a game to edit it. Swipe across it to strike it out. The receipt menu lets you rename the group or tear up the whole receipt. Tap **Desfazer** to undo a removal.
- Tap **Conferir** and enter the six drawn numbers, or mark the box under **Último resultado** to fill in the latest draw. **Limpar** wipes the numbers and forgets the last checked draw. The printer checks games from fewest to most hits. A game with more than six numbers can win several prizes at once.
- Tap **Pular** on the printer to skip ahead. Drag sideways to turn it, or scroll the finished roll to read earlier games. **Guardar** tears off the paper. Closing before the result is known keeps the previous draw.

There are no accounts. The app requests Caixa's latest public result when you open **Conferir** or open **Minhas cotas** for a winning receipt with missing rates. It sends no game, share or prize data. Without a connection you can still mark the numbers yourself. Each app keeps the games and last completed draw in a private local JSON file. The platforms share the file format. Your data stays on the device where you entered it.

## Running on Android

Open [android](android) in Android Studio with SDK 37 installed. Keep the repository together so Gradle can package the shared [fonts and licenses](ios/boloes/Fonts). Select the **app** configuration and an Android 11 or newer device with OpenGL ES 3.0.

The Gradle wrapper also builds from the command line. The Android Studio JDK 25 was used for verification.

```sh
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The installable APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Run `./gradlew :app:bundleRelease` for an unsigned release bundle. Use your own Android signing key for distribution.

Android's media volume controls the pen strokes, notes and printer sounds. The ringer can stay on vibrate. To hear the effects in an emulator, start it with audio output enabled.

To run the on-device suite, run the [Android test package](android/app/src/androidTest/java/com/gsampaio/bolao) in Android Studio on an emulator with system animations enabled. The tests use sample games and a temporary store.

## Running on iPhone

Open [ios/boloes.xcodeproj](ios/boloes.xcodeproj) in Xcode 27.3 or later. Choose your team and bundle identifier in Signing & Capabilities, then run the **boloes** scheme on iOS 27.3 or later.

## Trying the same games on both platforms

Both debug builds can start with four sample pools and 21 games, isolated from your saved receipts. In Android Studio, add `--ez demo true` to the launch flags. In Xcode, add `-demo YES` to the scheme's launch arguments.

For a quick check, enter **05, 19, 34, 42, 55, 60**. Game 7 in **Amigos** should win a Quina. Replacing 60 with 54 gives it a Sena.

## How it works

The Android app uses Kotlin, Jetpack Compose and Material 3. It follows Android's predictive Back gesture, input method, display insets, haptic settings, light and dark themes, and reduced motion setting. On short, wide windows the slip puts the controls beside the grid. TalkBack users can open a text list of all games from the printer's result.

The iPhone app uses SwiftUI and Metal. On both platforms, the receipt stack, open receipt and play slip share a single stage so the paper can move continuously between them. Archivo Italic sets the titles, Jost the slip and VT323 the thermal print.

| Component | Android | iPhone |
| --- | --- | --- |
| Games, cost, odds, prizes, storage and latest draw | [model](android/app/src/main/java/com/gsampaio/bolao/model) | [Model](ios/boloes/Model) |
| Screens, paper and motion | [ui](android/app/src/main/java/com/gsampaio/bolao/ui) | [Screens](ios/boloes/Screens), [Paper](ios/boloes/Paper) |
| Printer geometry, roll and coins | [printer](android/app/src/main/java/com/gsampaio/bolao/printer) | [Printer](ios/boloes/Printer) |
| Lighting and materials | [OpenGL ES shaders](android/app/src/main/res/raw) | [Metal shaders](ios/boloes/Printer/Shaders.metal) |
| Sound and haptics | [Feedback.kt](android/app/src/main/java/com/gsampaio/bolao/Feedback.kt) | [Synth.swift](ios/boloes/Support/Synth.swift) |

Both renderers build the printer from geometry in code. The receipt is drawn into a rolling texture and fed over a bending mesh. The display, lamps and key respond to the same timeline that counts the matches. Coins bounce against the casing and the floor.

The simple bet price is `Lottery.simpleBet` in both [Lottery.kt](android/app/src/main/java/com/gsampaio/bolao/model/Lottery.kt) and [Bolao.swift](ios/boloes/Model/Bolao.swift). Update both when the price changes.

## Good to know

Bolões is a personal record. It cannot place bets and has no affiliation with a lottery operator. Keep the original ticket and confirm results with the official source.

## License

[MIT](LICENSE). Archivo, Jost and VT323 are bundled under the [SIL Open Font License](ios/boloes/Fonts).
