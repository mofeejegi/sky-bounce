# Sky Bounce: the itch.io page

Text, pictures and settings for <https://mofeejegi.itch.io/sky-bounce>. Nothing here is on the page until you put it there.

The page was entered in GitHub Game Off 2026, which asks for no changes to the game while people vote: **upload nothing before 1 January 2027, 13:37 Pacific (22:37 in Lagos).**

## What to change, in order

1. **Uploads:** add `sky-bounce-web.zip`, tick "This file will be played in the browser", and delete the old zip.
2. **Short description** and **Description:** paste the two below over the old ones.
3. **Cover image:** `cover.png`.
4. **Screenshots:** delete the old six, then add the seven in `screenshots/`, in the order of their numbers.
5. **Edit theme:** `itch-theme/banner.png` as the banner (the old one says "five worlds"), `embed-background.jpg` behind the Run button and `page-background.jpg` behind the page.
6. **Trailer:** `sky-bounce-trailer.mp4` has the new graphics. Upload it where the old one is, then put its address in the page's video field.
7. Save, open the page in a private window and play one run.
8. **Devlog:** a new post with the update note below, if you want followers to hear of it.

## Title

Sky Bounce

## Short description (one line)

An endless trampoline climb through six worlds, from Earth to Europa, each with its own gravity.

## Description

She bounces by herself. You only steer.

Climb a sky of floating trampolines: land in the middle for a PERFECT, string perfects together to launch higher, and catch yourself with one mid-air boost per bounce. Miss a landing and you can still recover; the run only ends five trampolines below your highest landing.

On the way up the sky keeps changing: thermals that carry you up a river of stars, fields of hot air balloons that pop under your feet, hoop runs, meteor showers, hailstorms that freeze you in mid-air, gales that fill the sails you bounce on, two timing puzzles (spring launchers and a seesaw with a rock on it), and a bad-tempered sky-keeper on spring boots who comes after you with a net.

- One-thumb play on a phone, arrow keys on a computer
- Six worlds, each with its own gravity and weather. Reach one and you can start there from then on
- The 90-Second Dash: one fixed sky against the clock, with a top ten for each world, a ghost of the best run to race, and two players side by side on one keyboard
- A daily sky that is the same for everyone
- Mini-games: six sections of the sky to play by themselves, with levels to beat
- Missions, a shop, a journal of things spotted in the sky, and a hard No Boost mode

## How it uses the theme: SHIFT

The shift is a world shift. Climb past the top of one world and the run arrives at the next: Earth, then Space, the Moon, Mars, Jupiter and Europa. Each world shifts the rules under her feet. Space is a little lighter than Earth, so every bounce carries higher; the Moon has low gravity and no air; Mars is lighter than Earth and its air gusts; Jupiter is heavy, with a crosswind and drifting mats; Europa is low gravity on ice, where mats slide and bounces keep their speed. The same steering has to be relearned on every one.

## Controls

| | Keyboard | Touch |
| --- | --- | --- |
| Steer | Left / Right arrows | hold the sky left or right of her |
| Boost (once per bounce) | Space | BOOST |
| Dash (from teal pickups) | Shift | flick the sky sideways, or tap a side of DASH |
| Pause / restart | P or Esc / R | top-right buttons |

Two players in the 90-Second Dash: A, D, W and S on the left, the arrow keys on the right.

A new player's first PLAY is a one-minute practice sky that teaches all of it.

## Update note (for a devlog post)

**Title:** A new world, a new mode and a new look

Sky Bounce has had its biggest update yet.

- **Space,** a new world between Earth and the Moon. The climb goes past the aurora and a space station before it reaches the Moon.
- **The 90-Second Dash,** a new mode: one fixed sky against the clock, alone, against the ghost of the best run, or two players side by side on one keyboard.
- **New graphics.** Every sky, the clouds, the stars, the hoops and the jumper herself were redone with more depth.
- **Hail and gales.** Hail freezes you in mid-air for a moment. A gale fills the sails you bounce on and throws you up the sky.
- **Mini-games with levels,** six of them now.
- **A faster game.** Everything moves 20% quicker, and it is the obstacles that get harder as you climb.
- **Clearer results.** The card at the end of a run tells how near you came to your best and to the next world.

## Platforms

Plays in the browser (this page). The same code also builds for Android, iOS and desktop; those builds are not part of this page.

## AI disclosure (for itch.io's question)

The design and every decision in it are mine. The code was written with AI assistance: the game began on 15 November 2026 as a small browser prototype made with ChatGPT, and was rebuilt and grown from there in Kotlin (Compose Multiplatform) with Claude Code. Most of the art was painted by GPT image generation from written prompts, which are in the repository, and cut into sprites by a script; the clouds, the stars, the hoops and the space station are modelled and lit in Blender by scripts that are there too. All sound and music are synthesized by a script in the repository; nothing is sampled.

## Links

- Source: https://github.com/mofeejegi/sky-bounce (Apache License 2.0)
- Also playable at: https://skybounce.app

## Settings on the page

- Kind of project: HTML.
- Embed options: "Click to launch in fullscreen", and tick "Mobile friendly" (the game fits itself to any window, upright or wide).
- Genre: Platformer or Action. Tags: endless, arcade, casual, one-button, physics, mobile, game-off.

## Making it all again

```sh
./gradlew :webApp:composeCompatibilityBrowserDistribution   # the game: zip what is in productionExecutable, without the .map files
./gradlew :desktopApp:snapshots -Pposter                    # the cover, the screenshots and the theme's pictures
./gradlew :desktopApp:snapshots -Pfilm                      # the trailer (needs ffmpeg)
```
