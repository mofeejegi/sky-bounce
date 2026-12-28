# Sky Bounce

An endless trampoline climb, and a ninety-second race up the same sky for one or two players, built with Kotlin Multiplatform and Compose Multiplatform for Android, iOS, desktop and the web, from one codebase and with no game engine.

She bounces by herself; you only steer. Climb a sky of floating trampolines, land in the middle for a PERFECT, and keep going up, from Earth to the Moon, Mars, Jupiter and Europa.

**Play it in a browser:** <https://skybounce.app> · **Jam page:** <https://mofeejegi.itch.io/sky-bounce>

## Why this exists

I built Sky Bounce to find out how far Kotlin Multiplatform (KMP) and Compose Multiplatform (CMP) can be pushed for making a game: one simulation, one renderer and one set of menus, running on a phone, a desktop and a web page, drawn on Compose's own canvas. That question is the reason the project exists, and the rest of this README is mostly about how it went.

The worlds are there because I love planetary bodies and other worlds. A run climbs outward through real places, from Earth to the Moon, Mars, Jupiter and Europa, and each one has its own gravity, air and ground.

It is also an entry to [GitHub Game Off 2026](https://itch.io/jam/game-off-2026), whose theme is **SHIFT**. That is a happy coincidence. The game was not made for the jam: it was already being built, worlds and all, when I came across it, and my liking for planets happened to line up with the theme: the whole journey is a shift from one world to the next.

## The 90-Second Dash: made for a stand at an event

The Dash is Sky Bounce's entry to the [Cloud9 x JetBrains: Sky's The Limit hackathon](https://cloud9.devpost.com), in its Event Mini Game category: a game somebody can walk up to at a Cloud9 stand, play for a minute and a half and walk away from.

- **Ninety seconds, one sky.** Every turn is the same sky from the same trampoline, against a ninety-second clock after a count of three. The score is how high she got.
- **A faster game on its own course.** The Dash runs 20% faster than the main game. The course has a balloon field, falling meteors, a run of hoops and the launcher puzzle. Some of its trampolines disappear and come back, and some are half as wide. Hail falls through the second meteor shower, and a hit cancels the jump, slows the player and freezes the boost and the dash for three seconds.
- **The Keeper.** After the launchers a hunter with a net and a jetpack chases her, at most three trampolines behind. He gives up when she reaches the cloud above the next balloons, which has the seesaw on it. Most of the disappearing and small trampolines are on his stretch. If he catches her the turn ends there, and the height she reached is her score.
- **Five worlds to choose from.** Earth, the Moon, Mars, Jupiter and Europa are all open on the Dash's start screen, each with its own gravity and air, so each is a different turn.
- **A fall costs two seconds.** Three trampolines down, the clouds carry her back to the highest one she reached and hold her there for two seconds while the clock runs.
- **A funny game over screen.** A turn ends with a short cartoon of the place it ended in: flat under the seesaw's rock, head first in a cloud beside the launcher, sulking in the Keeper's net, frozen to the chin in the hail. There are eight of them. The height counts up and gets a word of praise (1,110 m is a great score, with confetti).
- **A board for each world.** A turn that makes its world's top ten asks for two or three initials. The ten best in each world are kept on that machine, a turn nobody signs is left off, and a board can be cleared at the start of a day by holding a button down.
- **A ghost to beat.** The run at the top of that world's board is replayed beside the next player, as a pale shape with its initials that jumps, turns and dives as its player did, and its height is the ribbon across the sky.
- **Two players, side by side.** On a desktop or in a browser with a keyboard, two people climb the same sky at once, each in their own half of the window: A D W S on the left, the arrow keys on the right.
- **A leaderboard for the crowd.** In a browser on a computer, the Dash's start screen has an **Open leaderboard** button. It opens a second window of the same browser, to drag to a second monitor: the top ten in large type, each player's height and the clock while a turn is played, one player or two, and new rows lit as they go up. When nobody is playing it goes round the worlds' boards. The two windows talk to each other directly, so it needs no server.
- **No Wi-Fi needed.** In a browser, one visit online is enough: after that the game opens, plays, and keeps and shows its leaderboard with no network at all. When there is a network, a new version still shows on the next load.
- **It looks after itself.** Started for a stand, the game opens on the Dash, and a result nobody has touched for 25 seconds gives way to the Dash's start screen again. A result that is asking for initials stays until somebody adds them or presses **Skip**. The rest of the game is still there for anyone who wants to see it, a BACK away, and on the main menu the Dash's row pulses so it is the first thing a passer-by sees.

To start it for a stand:

```sh
./gradlew :desktopApp:run --args="--cloud9"     # desktop, in a wide window
```

On the web, add `?cloud9` to the address: <https://skybounce.app/?cloud9>. For a second monitor, press **Open leaderboard**, drag the new window across and press **Full screen** in it, before making the game itself full screen. Use the same browser for both: another browser keeps its own boards. Without either, the Dash is one row of the main menu, the leaderboard's button is still on its start screen, and the rest of the game is as it was.

## Built with JetBrains tools

Sky Bounce is written with JetBrains' language and UI framework, in JetBrains' IDE; the project settings are in [.idea](.idea).

| Tool | What it did here |
| --- | --- |
| **IntelliJ IDEA** | The IDE the project is developed in: the simulation, the shared renderer and menus, the four platform apps, the Gradle build and the web page are all open in it as one project. |
| **Kotlin Multiplatform IDE plugin** | Lets IntelliJ IDEA treat the project as one app on four platforms: it runs the Android, iOS, desktop and web versions from the same window, moves between a shared `expect` declaration and each platform's `actual`, and checks that the machine is set up to build them all. |
| **Kotlin and Kotlin Multiplatform** | The language, and the compiler that turns one simulation into JVM, native, JavaScript and WebAssembly code. |
| **Compose Multiplatform** | Draws everything: the game itself on one canvas, and every menu around it, on all four platforms. |

## What is in the game

- **Steering is the whole game.** She bounces automatically; you move her sideways in the air. Each trampoline's tilt shapes the next bounce.
- **Perfects, a boost and a dash.** Landing in the middle is a PERFECT, and perfects in a row launch her higher. One mid-air boost per bounce catches a bad jump, and banked dashes dart her sideways.
- **Room to recover.** A run ends when she drops five trampolines below her highest landing.
- **Five worlds,** each with its own gravity and weather, reached by climbing past the top of the one before.
- **A sky that keeps changing:** thermals, fields of hot air balloons that pop underfoot, hoop runs, meteor showers, hailstorms to dodge or dash through, gales whose gusts fill the sails she bounces on and throw her up the sky, two timing puzzles (spring launchers, and a seesaw with a rock on it), and a sky-keeper on spring boots who chases her with a net.
- **The 90-Second Dash:** a fixed sky against the clock, with a leaderboard, a ghost of its best run and a two-player race (above).
- **Things to come back for:** a daily sky that is the same for everyone, missions, stars and a shop, a journal of things spotted in the sky, a hard No Boost mode, and mini-games that take one section of the sky at a time, with levels to beat.
- **A one-minute practice sky** teaches all of it the first time, with a thumb on the sky, a tilted phone or a keyboard.

Every rule, number and control is in **[GAME_RULES.md](GAME_RULES.md)**.

## One codebase, four platforms

What the experiment has shown so far:

- **Almost all of it is shared.** About 11,000 lines of Kotlin are common to every platform: 3,300 for the simulation (`core/`) and 7,750 for the renderer, HUD, menus and input (`shared/`). The code that is written per platform comes to about 700 lines of Kotlin and Swift, plus the web page that loads the game.
- **One simulation everywhere.** `core/` is pure Kotlin with no Compose or platform code. Its 144 tests run on the JVM, in JavaScript, in WebAssembly and on the iOS simulator, and a plain-JavaScript mirror of it is checked against the Kotlin step for step.
- **One renderer.** A run is drawn on a single Compose canvas: painted sprites, a jointed character, text and effects. There is no game engine underneath.
- **What each platform still needed for itself:** a way to play sound (SoundPool and AudioTrack on Android, AVAudioPlayer on iOS, Web Audio in a browser, a software mixer on the desktop), the motion sensor for tilt steering, somewhere to keep the save, and an entry point.
- **The web took the most work.** A first visit downloads about 17 MB, nearly half of it in 297 pictures, so the game has its own loading screen that asks for many at once and retries any that fail; browsers steal touches, lose their graphics context and block sound until the page is touched; and one address bug made the game silent on itch.io. The details are in [DEVELOPMENT.md](DEVELOPMENT.md).
- **What is not shown yet.** The target is 60 frames a second. That was measured on an Android emulator and, for an earlier build, on one Samsung phone. In Chrome on a laptop (an M2 Max, a 1920 by 992 window) a whole two-player turn of the Dash held 119 to 120. It has not been measured on iOS, on a modest PC, or for the current build on a phone, and several parts of the game have not been played by anyone but their author. [DEVELOPMENT.md](DEVELOPMENT.md) lists all of it.

## Project layout

| Path | What it is |
| --- | --- |
| `core/` | The game simulation (`Run.kt`) and everything that outlives a run (`Progress.kt`: profile, missions, shop, daily sky). Pure Kotlin, no Compose or platform code. Fixed 120 Hz step, seeded layout, events. |
| `shared/` | Compose UI: renderer, HUD, menus, input, per-platform settings storage and audio players, the art in `composeResources/drawable` and the sounds in `composeResources/files/audio`. |
| `androidApp/`, `iosApp/`, `desktopApp/`, `webApp/` | Thin platform entry points. |
| `art/` | Art pipeline: prompts, raw generated sheets and the sprite build script. See [art/README.md](art/README.md). |
| `audio/` | `build.mjs` writes every sound and the music as WAV files. See [Sound](DEVELOPMENT.md#sound). |
| `web-prototype/` | Plain-JavaScript version of the same simulation (stars, worlds and set pieces included; not missions or menus). It is the bridge to the first prototype (v0.2): its tests compare against that prototype's behaviour, and it exports the fixture the Kotlin tests check against. Its graphics are the older code-drawn art, with plain shapes for stars, balloons, hoops and cushions. |

## Run it

```sh
./gradlew :desktopApp:run                         # desktop window
./gradlew :desktopApp:run --args="--cloud9"        # desktop, opening on the 90-Second Dash for a stand
./gradlew :webApp:wasmJsBrowserDevelopmentRun     # web (Wasm); jsBrowserDevelopmentRun for JS
./gradlew :androidApp:installDebug                # Android, debug
./gradlew :androidApp:installProfile              # Android, optimised and non-debuggable
```

iOS: open `iosApp/iosApp.xcodeproj` in Xcode and run, or build with `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -sdk iphonesimulator`.

## Test it

```sh
./gradlew :core:jvmTest :core:jsNodeTest :core:wasmJsNodeTest :core:iosSimulatorArm64Test
node --test web-prototype/tests/
node --test webApp/tests/          # the finished web version with no network (needs Chrome, and the site built first: see DEVELOPMENT.md)
./gradlew :desktopApp:snapshots   # renders the real game screen offscreen to desktopApp/build/snapshots/*.png
```

What the tests cover, how the web version is published, how the sound is made and the frame-rate measurements are in [DEVELOPMENT.md](DEVELOPMENT.md).

## How it was made

The design and every decision in it are mine. The code was written with AI assistance: the game began as a small browser prototype made with ChatGPT (called Springbound), and was rebuilt and grown from there in Kotlin with Claude Code. The pictures were painted by GPT image generation from the written prompts in `art/prompts` and cut into sprites by `art/build.mjs`. Every sound and the music are synthesized by `audio/build.mjs`; nothing is sampled or downloaded.

## Licence

Copyright 2026 Mofe Ejegi.

Licensed under the Apache License, Version 2.0 (the "License"); you may not use this project except in compliance with the License. A copy is in [LICENSE](LICENSE) and at <http://www.apache.org/licenses/LICENSE-2.0>. Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language governing permissions and limitations under the License.

The two typefaces in `shared/src/commonMain/composeResources/font`, Inter and Quicksand, belong to their authors and are under the SIL Open Font License: see [licenses](licenses).
