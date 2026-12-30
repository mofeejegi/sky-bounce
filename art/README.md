# Sky Bounce art pipeline

All game art is generated as large sheets, then cut into game-ready sprites by a script. Replace any raw sheet with hand-made art of the same layout and rerun the build to swap it in.

```text
art/prompts/*.txt     what each sheet should contain (+ _style.txt, shared art direction)
art/prompts/*.ref     optional reference images for a prompt, one path per line (relative to art/)
art/generate.sh       asks the Codex CLI image tool to paint a sheet -> art/raw/<name>.png
art/blender/*.py      the solid things, modelled and lit with Blender (clouds, stars, hoops, dust, fire); render.sh -> art/raw/render/*.png
art/build.mjs         removes the key colour, cuts and scales sprites -> art/cut/*.png (not committed), then packs them
                      and the backdrops as WebP -> shared/.../composeResources/drawable (needs cwebp: brew install webp)
art/review/           the cut sprites flattened on a plain colour, for eyeballing
art/skies/*.sky       one file a sky: what to cut out of its paintings, and where the game puts each piece
art/sky.mjs           cuts and packs the skies -> shared/.../composeResources/files/skies
art/her.mjs           cuts her out of her three paintings, works out her form for the light, and packs her -> drawable/her*.webp and render/HerSheet.kt
art/preview.sh        draws a sky, or her close up, as the game shows them -> art/review (seconds, without starting the game)
art/tools/png.mjs     dependency-free PNG codec and image helpers (Node 18+)
art/tools/scenery.mjs cuts scenery, and her, out of the background colour without a coloured fringe
art/tools/sheets/     makes the sheets in art/raw that are made from other sheets (see "The skies")
```

## Regenerate

```sh
art/generate.sh parts_a character character2 character3 character4 character5 character6 body1 body2 body3 body4 body5 body6 body7 body8 trampolines pickups clouds bg_lowlands bg_canopy bg_gardens bg_wildblue bg_aurora bg_moon bg_cosmos
art/generate.sh bg_luna1 bg_luna2 bg_luna3 bg_mars1 bg_mars2 bg_mars3 bg_storm1 bg_storm2 bg_storm3 bg_frost1 bg_frost2 bg_frost3 beds_luna beds_mars beds_storm beds_frost keepsakes1 keepsakes2 keepsakes3 tokens planets gate hotair hoop
art/generate.sh planet_mars   # painted from planets.png, so it comes after it
art/generate.sh sights_earth sights_orbit sights_mars sights_jove slings
art/generate.sh meteors   # painted from beds2.png, so it comes after it
MODEL=gpt-6.2-sol EFFORT=medium art/generate.sh hail hail_mist hail_ice   # the stones are painted from meteors.png; then: node art/build.mjs hail
MODEL=gpt-6.2-sol art/generate.sh fly_swallow fly_goose fly_hawk && MODEL=gpt-6.2-sol art/generate.sh swallow_parts goose_parts hawk_parts   # the parts are painted from the whole birds
MODEL=gpt-6.2-sol art/generate.sh keeper_parts keeper_faces keeper_front keeper_net_parts   # the Keeper's rig and his net; then: node art/build.mjs keeper
MODEL=gpt-6.2-sol art/generate.sh launcher_parts   # the launcher puzzle's spring launcher; then: node art/build.mjs launcher
MODEL=gpt-6.2-sol art/generate.sh canopy_sky canopy_land canopy_near   # a sky in layers, three or four paintings each; then: node art/sky.mjs canopy
MODEL=gpt-6.2-sol art/generate.sh her_body her_heads her_front   # her; then: node art/her.mjs
art/blender/render.sh   # the clouds and the stars; then: node art/build.mjs sky
art/generate.sh heads tutor_thumb4 tutor_tilt && art/generate.sh head_calm   # head_calm is painted from heads.png, so it comes second
art/generate.sh beds2 && art/generate.sh beds2_luna beds2_mars beds2_storm beds2_frost   # the planets' sets are painted from beds2.png
node art/build.mjs
```

`generate.sh` uses the Codex CLI bundled with the ChatGPT desktop app, model `gpt-6.1-sol` at low reasoning effort. Override with `CODEX=`, `MODEL=` or `EFFORT=`. It needs a signed-in Codex profile and sends only the prompt text and reference sheets. Each sheet takes about a minute.

Generation is not deterministic: a regenerated sheet will differ, so the per-sprite numbers in `build.mjs` (pose anchors, mat line) must be re-checked against the new sheet. Look at `art/review/` after every build.

### Things made with Blender

Scenery that is far off and soft is painted. What is solid and has to take the light is modelled: `art/blender/render.sh` renders it with Blender 5.3 (free, `brew install --cask blender`; it runs without a window), and gives the same picture every time. `render.sh star` renders one thing only. All of it takes about a quarter of an hour on an M-series Mac. It renders one thing at a time: four at once filled the graphics card's memory, and the browsers that were open lost their picture.

- **Clouds** (`cloud.py`) are volumes of vapour, lit by one light at a time. The picture is not in colour: red holds how much of the sun reaches each point, green the open sky above, blue the glow from below, and alpha how thick the cloud is. The game gives each of the three its colour for the hour and the world, and adds them up (`Light` in `Depth.kt`), so one set of clouds serves every sky. The sun is at the upper right, so these pictures must never be mirrored.
- **Stars** (`star.py`) are a bevelled star in 24 steps of half a turn, which is all of it: a star looks the same from behind.
- **Hoops** (`hoop.py`), one for each world, in two halves: the far one is drawn behind her and the near one in front, so that she goes through it (`Hoops.kt`). A pennant is drawn at 16 places round the ring, and a lamp hangs from the near side. `art/raw/render/hoop_notes.json` says where they hang. These are in ordinary colours.
- **Small things** (`bits.py`): her safety balloons turning, the scraps of a popped one, confetti, and what drifts in the air of three worlds (`Solids.kt`). Scraps and confetti are grey, and the game colours them.
- **Dust, launchers and the seesaw** (`air_puffs.py`, `air_launcher.py`, `air_seesaw.py`): three puffs of dust from bursting out to gone, a ring of vapour, and the cloud things of the two puzzles, lit live like the clouds. The gold and the wood are pictures of their own, in ordinary colours (`Vapour.kt`).
- **Fire** (`fire.py`): the blaze round a meteor (one of fire, one of dust and ice) and the flame of the Keeper's jetpack, 12 steps of a loop each. A meteor's meets the rock in front and is torn off behind it in long streaks; the game draws two of them at different paces, so that no loop is seen, with sparks and a glow on the front of the rock (`drawTail`, `drawBow`). Red is how hot it is there and green how much light falls on it; `Fire` in `Vapour.kt` has the colours for each rock.

## The skies

All twenty skies are in layers. Low Orbit's (`orbit`) are made with Blender: `art/blender/orbit_sky.py` paints the air, the Earth and the globe on the menu, and `station.py` builds the station and the zone's keepsake (`render.sh orbit station`, then `node art/sky.mjs orbit` and `node art/build.mjs orbit`). For the others Codex paints three or four sheets each, with its older flat painting (`bg_*`) as the reference for colour and subject: the open air, the far land, what stands near, and for some a sheet of light on black. The sun is at the upper right in all of them, as it is for the clouds and for her. `art/skies/<name>.sky` says what to cut from the sheets and where each piece goes; the head of `art/sky.mjs` explains the first kind of line and `drawScenery` in `Depth.kt` the second. After a change:

```sh
node art/sky.mjs canopy
art/preview.sh canopy     # art/review/sky_canopy.png: five heights on a phone and two on a wide screen
```

`./gradlew :desktopApp:previewKit` has to be run once before the first preview, and again when the game's own code has changed. The colours of a sky's light are in `ZONE_LIGHT` in `Depth.kt`.

A few sheets in `art/raw` are made from others by the scripts in `art/tools/sheets`: single pieces lifted off a sheet where the boxes of two overlap, skies brought nearer the colours of their first painting, and haze or icicles with the background's colour taken out. If a sheet is painted again, these have to be made again too. Each of the `.sky` files that use one says what it is.

## Her

Three sheets, painted in an even light from the front, with nothing on them lit from one side: `her_body` (torso, upper arm, forearm and hand, thigh, lower leg and boot from the side; its head is not used), `her_heads` (the four faces in three-quarter view) and `her_front` (head and torso from the front, an open hand and a fist from the back, and an open palm). `node art/her.mjs` cuts them, sets every bone straight, and makes three pictures with the pieces in the same places:

- `her.webp`: her colours.
- `her_form.webp`: her form. Red says how far each point faces to the right or the left, green up or down, and blue how near it is to her outline. It is worked out from her outline, as if each piece were blown up like a cushion, and from the folds in the paint.
- `her_dye.webp`: her jacket and scarf alone, in grey, for the shop's colours.

The game lights her with it as it draws her (`Figure.kt`): shade on what faces away from the sun, light on what faces it, and a bright edge there, in the colours of the sky she is in. The sun stays at the upper right however she turns or tumbles. `art/preview.sh her 0,2,3` draws a strip of her close up under the skies of those zones.

## What the build does

The names below are those of the cut sprites. In the game's resources each has the same name and ends in `.webp`: a third of the size, with no difference to be seen at the size they are drawn. `node art/build.mjs packing-only` packs again without cutting.

| Sheet | Layout | Output | Anchor (the image centre) |
| --- | --- | --- | --- |
| `body1..8` | 4 poses in a row, magenta background | 32 × `pose_*.png` (448×448): 27 jump frames, an idle frame and 4 turn-around frames. No longer in the game (`RETIRED` in `build.mjs`) | the body centre, set per pose in `POSES` |
| `parts_a` | 6 pieces in a row | `part_head/torso/upperarm/forearm/thigh/shin.png`, and `part_hand` and `part_foot`, cut from the forearm and the lower leg at the wrist and the ankle (`JOINTS` in `build.mjs`), and `part_torso_inside` (see below) | none: the rig sets each piece's joint and size (`drawRig` in Renderer.kt) |
| `parts_front` | her head and her torso seen from the front, painted from `parts_a` and a turn-around painting | `part_head_front.png`, `part_torso_front.png`, `part_torso_front_inside.png`, and `oops_blink.png`, the same head with its eyes closed by the build (for the turns on the Dash's result card) | shown while she turns round; joints in `RigShape.FRONT_*` |
| `head_calm`, `heads` | one head; four heads in a row | `part_head_joy/worried/grit.png`, all 296×268: the reaction faces | The four expressions were painted on one sheet and the calm head from that sheet as its reference. The build scales and shifts each of the four to lie exactly over the calm head (best overlap of their silhouettes, printed as a percentage: 96–98%), so the faces share one canvas and one pivot (`RigShape.FACE_*`). `art/review/heads_row.png` shows the five side by side and laid over one another. The calm and blink heads are written to `art/review` only: her everyday head is still `part_head` from `parts_a`, because that is the head in the turn-around paintings. |
| `fiend_ideas`, `fiend`, `fiend_cycle`, `fiend_acts` | `fiend_ideas`: three candidate villains in a row (kept for choosing). `fiend`: the chosen one, the sky-keeper, in four poses 2×2, painted with the third candidate (`raw/fiend_ref.png`) as the reference. `fiend_cycle` (one bounce in six poses) and `fiend_acts` (six actions). All with model `gpt-6.2-sol` | none any more: these were his thirteen whole-body paintings, which moved in steps. They stay in `raw/` as the references his rig parts were painted from | - |
| `keeper_parts`, `keeper_faces` | `keeper_parts`: his body in eight pieces for a jointed rig, painted from `fiend_ref` and `fiend_cycle`: top row head (not used), torso with jetpack and scarf, net; bottom row upper arm, forearm and fist, thigh, lower leg, spring boot. `keeper_faces`: four heads in a row (scowling, shouting, gleeful, dazed), painted from an earlier three-head sheet (`raw/keeper_heads_ref.png`) so the helmet is the same in all four. Model `gpt-6.2-sol` | `keeper_torso/net/upperarm/forearm/thigh/shin/boot.png` and `keeper_face_0` … `3` (194×180, one canvas) | none for the parts: the rig sets each piece's joint and size (`KeeperShape` in Renderer.kt, read off gridded copies by eye). The faces are split at the emptiest column between each pair (a tuft can touch the next helmet) and shifted to the best overlap with the first (printed: 93–95%). Soft key, because his helmet is glass and the net is open: see-through pink is pulled back to white and the faint film the key leaves on the background is cleared. Cut about twice the size he is drawn at. |
| `keeper_front` | His scowling head and his torso seen from straight in front, two pieces in a row, painted from `keeper_parts` and `keeper_faces` with model `gpt-6.2-sol`: for the middle of a turn | `keeper_head_front` (184×170), `keeper_torso_front` (173×160). Same soft key; cut to the scale of the pieces above |
| `keeper_net_parts` | His net taken apart, three pieces in a row, painted from `keeper_parts` and `fiend_ref` with model `gpt-6.2-sol`: the frame (handle and hoop, nothing in the hoop), the bag hanging limp (a long teardrop of open cord mesh), and the bag full (a round sack with a gathered neck, empty). The net painted on `keeper_parts` is no longer used | `keeper_hoop` (106×260), `keeper_bag` (98×240), `keeper_sack` (276×340). The build prints each piece's width against its height; `KeeperRig.HOOP`, `NetBag` and `Sack` in the game are set from those |
| `launcher_parts` | The spring launcher of the launcher puzzle taken apart, three pieces in a row seen side-on, painted from `clouds` with model `gpt-6.2-sol` so that it is made of the cloud it stands in: a cushion of cloud with a gold band and chevron, a coil of twisted cloud, and a low mound. (A first version in brass, wood and red leather looked out of place on the clouds; it is kept as `raw/launcher_parts_v1_brass.png`.) The build takes the three largest shapes left to right, saves them as `launcher_plate`, `launcher_spring` and `launcher_base`, and prints each one's width against its height (`Renderer.kt` draws the cushion and mound by width, squeezes the coil between them, tints all three like the cloud floor and draws a tuft of that floor across the foot). |
| `beds2`, `beds2_luna`, `beds2_mars`, `beds2_storm`, `beds2_frost` | 2×2, painted from `trampolines` (the home set) and from `beds2` (the planets) as the reference | `bed_crumble`, `bed_blink`, `bed_bumper`, `bed_crumble_broken` and the same with `bed_luna_`, `bed_mars_`, `bed_storm_`, `bed_frost_` (640 wide) | the same mat line as the plain trampoline, measured from the top of the rim. Each has loose bits (rubble, sparkles), so the rim is found as the largest connected shape in its cell. Pink reflections of the key colour on springs and sparkles are pulled to rust or white. |
| `tutor` | `tutor_thumb4` (a right hand reaching in with its thumb, as its owner sees it holding the right-hand edge of a phone; painted from `tutor_v1_pointing_hand.png` so that it keeps that hand's slender build, skin and plain cuff) and `tutor_tilt` (a phone held in a hand) | `icon_thumb.png` (576 tall): the hand of the tutorial's gesture hints and the How to play button, mirrored in the game for the left hand. `icon_tilt.png` (448 tall): the phone that leans in the tilt hint | each trimmed. The build prints where the thumb's pad and the middle of the phone's screen are, as fractions of the sprite: the game places and turns them by those points (`THUMB_PAD_*`, `TILT_MID_*` in `Coach.kt`), so copy them across after a repaint. Three earlier thumbs are kept in `raw/` only as a record of what not to do: `tutor_thumb_v1_back_of_fist` (could be taken for a rude gesture), `tutor_thumb_v2_thumbs_up` (shipped for an hour, cropped to the thumb: bloated, wrinkled and orange, and the owner called it an abomination) and `tutor_thumb_v3_hitchhiker` (clean, but reads as thumbing a lift) |
| `trampolines` | 2×2 | `bed_normal/power/drift/rotate.png` (640 wide) | centre of the mat surface line (`BEDS.mat`) |
| `pickups` | 2×2 | `pickup_*.png` (192×192) | orb centre |
| `clouds` | 3×2 | `cloud_1..6.png` | trimmed |
| `beds_luna`, `beds_mars`, `beds_storm`, `beds_frost` | 2×2, painted from `trampolines` as the reference | `bed_<world>_normal/power/drift/rotate.png`; Space's (`bed_space_*`) are the Moon's in the station's colours (`node art/build.mjs beds_space`) | the same mat line as the home sheet, measured as a fraction of the rim width |
| `<sky>_sky`, `<sky>_land`, `<sky>_near` and others | see "The skies" below | `files/skies/<sky>_*.webp` and `<sky>.sky` | set in `art/skies/<sky>.sky` |
| `her_body`, `her_heads`, `her_front` | see "Her" below | `her`, `her_form`, `her_dye` | her joints, in `HerSheet.kt` |
| `render/tower`, `broad`, `plump`, `low`, `wave`, `streak_a`, `streak_b`, `heap_a..d` | from Blender | `vapour_*`: seven drifting clouds, and four broad heaps for the bank at the bottom and the cloud cushions | centre |
| `render/star_*`, `render/bigstar_*` | from Blender, 24 pictures each | `star_turn` (6×4 cells of 96), `bigstar_turn` (6×4 cells of 128) | centre of each cell |
| `tokens` | 2×2 | `icon_star`, `icon_bigstar`, `icon_rank`, `icon_journal` (160×160) | centre |
| `planets`, `planet_mars` | 2×2; one globe, painted from `planets` as the reference | `planet_earth/moon/storm/frost.png`, `planet_mars.png` (256×256) | centre |
| `keepsakes1`, `keepsakes2`, `keepsakes3` | 2 rows × 4; 2 rows × 4; 1 row × 3 | `keepsake_0..18.png` (176×176), numbered in the order they were made: the third sheet is Mars's three (10–12), and the second sheet's last six are Jupiter's and Europa's (13–18). Low Orbit's is `keepsake_orbit.png`, from Blender | centre |
| `sights_earth`, `sights_orbit`, `sights_mars`, `sights_jove` | 2 rows × 4 each | `sight_0..31.png` (256×256): the background life, numbered in the order of `Sights.all` (Sights.kt) | centre. These sheets use the soft key, because several sprites are see-through (the comet, dust devils, the ice plume, a mesh dish). See-through paint comes out pink over the key colour, so the sprites listed in `SIGHT_TONE` have it pulled to white, a warm flame, gold or ochre. Most were painted with the light from the left: `SIGHT_MIRROR` in `build.mjs` turns those round that the game never does, and the five moons are given the shade of a ball. |
| `swallow_parts`, `goose_parts`, `hawk_parts` | a bird taken apart: its body without wings on top, and below it one wing lying flat, its upper side and its underside; painted from `fly_swallow`, `fly_goose` and `fly_hawk` (the whole birds in four wing positions, no longer used in the game) | `fly_<bird>_body`, `_over`, `_under` (144 to 256 wide) | The shoulder end of a wing is at its right-hand edge and its leading edge at the top; the two sides are cut to the same box. The game bends the wing along its length and beats it in three dimensions, showing whichever side faces the view (`WingBeat.kt`, which also says where the wings join each body). The hawk's wings were painted with a green band, which the build turns brown (`warmed`). `./gradlew :desktopApp:snapshots -Ponly=birds` draws every bird through a glide and a beat |
| `slings` | 2 rows × 3 | `sling_0..5.png` (224×224): the round bodies of the slingshot runs, one per world and a golden spare | centre |
| `meteors` | 2×2, painted from `beds2` as the reference | `meteor_0..3.png` (400 wide): a round rock with a flat top and a small target trampoline on it | the mat's surface line, 0.078 of the width below the top (`METEOR.mat`). The trampoline is 0.71 of the rock's width (`METEOR_MAT_SHARE` in Renderer.kt). `meteors_v1.png` is the first painting (flat slabs with a full-width trampoline), not used. |
| `hail` | 2 rows × 5, painted from `meteors` as the reference with model `gpt-6.2-sol` | `hail_0..9.png` (112×112): two hailstones for each world, a column each (Earth, the Moon, Mars, Jupiter, Europa; Space has Earth's) | centre. Realistic ice and rock, like the meteors: a first painting with outlines and flat facets looked like a cartoon beside them. The build lifts Earth's two toward white. |
| `hail_ice` | one full-bleed texture, with model `gpt-6.2-sol` | `hail_ice.png` (420×280): the ice over the boost and dash buttons while a hailstone has her stunned, cut to their shape by the game (`Frozen` in Hud.kt) | |
| `hail_mist` | 3 wisps, one above the other, painted as light on black with model `gpt-6.2-sol` | `hail_mist_0..2.png` (480 wide): the short curve of mist over her in a thermal while it hails. Brightness becomes opacity | centre. The game fades them into one another so that the mist never stands still (`drawMist` in Renderer.kt). |
| `gale_sails` | 2×2, painted from `trampolines` as the reference | `sail_full`, `sail_slack`, `sail_struck`, `sail_torn` (406 to 554 wide): a gale's sail full of wind, slack, with her weight on it, and torn; and `sail_*_stripe`, the green stripe of each alone in grey, which the game lays over it in the colour of the other worlds | where she lands, the middle of the hoop. The hoop is as wide in all four (`SAILS` in `build.mjs`, `SAIL_UNIT` in render/Gale.kt). The wind blows to the right in every picture: the full and the struck sail were painted with their ribbons streaming into it, so the build mirrors them (all but the pennant, which was right), and it takes the torn one's ribbons off |
| `gale_front`, `gale_streams` | the front of a gust, and 4 streamers one above the other, painted as light on black | `gale_front` (900×600), `gale_stream_0..3` (900 wide). Brightness becomes opacity (`vapour` in `build.mjs`) | the front's leading edge is at 760 of its 900. All blow to the right; the game mirrors them. One set serves every world, recoloured as it is drawn (`GALES` in render/Gale.kt). The streamers are also the wind of the rest of the sky (`drawBreeze`) |
| `hotair` | 2×2 | `hotair_1..4.png` (256×336): the hot air balloons of the balloon fields | the round envelope is the same circle in every sprite: centre (128, 124), radius 116 px. That circle is what she bounces off (`HOTAIR` in `build.mjs`, `HOTAIR_CY` / `HOTAIR_R` in Renderer.kt) |
| `hoop` | one wide sprite | `hoop.png` (640 wide): the hoop in the Dash's end scene (in play they are modelled: see "Things made with Blender"). Pink reflections of the key colour on its polished rim are pulled to brass | the middle of the ring (its widest row), so the sprite's full width is the hoop's rim |
| `gate_posts` | five posts in a row, one for each world but Space, whose post `gate_post_space.png` is the Moon's in other colours | `gate_post_0..4.png`: the posts of the gates between zones. The bunting between them is drawn in code (`Markers.kt`). The older `gate` is no longer in the game | the foot of the post |
| `bg_*` | portrait 1024×1536 | none any more: the first, flat backdrops. The game no longer has them, but the skies of today were painted from them (they are named in the `.ref` files). The game's `bg_*.webp` are its own pictures of today's skies, 1024×768, made by `art/flat.sh`, and `still_*.webp` are each sky's open air at 192×288, made by `art/sky.mjs` | full-bleed. The small airs are what is seen until a sky's layers are in; the others are behind the Dash's end scenes (`painting` in `Skies.kt`) and on the scoreboard's page |

Sprites are painted on flat magenta (`#FF00FF`) and keyed out. Edge pixels are un-mixed so there is no pink fringe; clouds use a soft key that keeps their feathered edges. The small wisps under each trampoline are rebuilt as white cloud, because they were painted pink and the key would half-erase them.

In play she is drawn from `her.webp` (see "Her" below). The racing ghost is the same figure in pale gold. The older `part_*` pieces are used only in the Dash's result scenes. In the `part_*` sheet her jacket was painted as an empty bell seen from a little below, with the dark inside of its back showing under the hem. The build cuts that inside off along the hem (`splitLining`) and keeps only what shows where the jacket falls open in front; it is drawn behind her legs and the cloth before them, so that her legs go up into the jacket. `parts_b.png` is an alternative parts sheet that is not used.

The character's loose scarf tails are not in the art. `character*.png` are the first-generation sheets with painted tails; `body1..6` are the same poses with the tails painted out (generated from them as references), and `body7..8` were painted without tails. The game simulates and draws the tails (`Scarf.kt`), attached at her neck.

`pickup_bubble.png` (slow sky) is still produced but unused: slow sky was removed from the game.

## Scarf and jacket colours

(For the older `part_*` pieces, in the Dash's result scenes. For her in play see "Her" above.)

The shop's colours are not repainted art. The last step of the build cuts grey masks from the finished sprites: `part_torso_scarf`, `part_torso_jacket`, `part_upperarm_jacket`, `part_forearm_jacket`, and `part_torso_front_scarf` and `part_torso_front_jacket`. (The eight `pose_turn_*_scarf` and `_jacket` masks are left over from when the turn was whole-body paintings, and nothing uses them.) A mask holds the garment's pixels with their shading but no colour; the game draws it over the sprite multiplied by the chosen colour. The garments are found by colour (the scarf is a strong orange, the jacket a muted green), and the scarf also by position, so the belt and her skin are left alone. `art/review/recolour_*.png` shows each sprite recoloured in test colours: check them after rebuilding, because a regenerated sheet may need the thresholds in `build.mjs` adjusted.

The thermal's rising air (`Effects.kt`) and the best-height ribbon (`Markers.kt`) are drawn in code, not painted. Cloud cushions are rows of the painted `cloud_2` and `cloud_4` sprites.

## Known rough edges

- `body3` was painted about 10% larger than the other sheets and `body7` about 15% larger; `build.mjs` compensates with a per-pose `scale`.
- Poses are separated by connected shape, so a sheet where two poses touch would be cut as one.
- The flat backdrops (`bg_*`), 1024 px wide, are seen only until a sky's layers have arrived.

## Seesaw (`seesaw_parts`)

One sheet, two pieces on magenta: the plank lying level (a driftwood board with a cloud cushion tied to each end and a gold band at its middle) and the rock. `node art/build.mjs seesaw` cuts them into `seesaw_plank` and `seesaw_rock` and prints how far down the plank's picture the top of the bare board is; `Renderer.kt` (`SEESAW_BOARD_TOP`) lines that edge up with the line the rules land her on, so if the plank is repainted, copy the printed number there. The pivot is the launcher's cloud mound, shaded.


## The Dash's result card (`oops_*`)

Eight comic scenes, one for each part of the course a turn can end in. `DashOops.kt` moves them, and each is a loop of a few seconds.

**In four of them she is jointed** (seesaw, launcher, hoops, balloon): the same painted pieces as in the game, moved by `Doll.kt`, which also puts a hand or a foot of hers on a given spot. For these there are two sheets:

- `oops_heads`: six comic faces in two rows of three (yelling, straining, dazed, uh-oh, wincing, fed up). `heads.png` is their first reference, and `node art/build.mjs heads` fits each to the same outline and pivot as the faces she has in the game.
- `oops_hands`: a fist, a splayed hand, a flat hand (its thumb is toward us, so it is only ever her far, left hand), a tiny parasol and the limp cloth of an empty balloon. `node art/build.mjs oops` rounds each wrist off about its joint and prints where the joint is; copy that into `OopsArt` in `GameArt.kt`.

**In the other four she is one painting** (`oops_a`, `oops_b`, `oops_c`, `oops_props`): waiting on the meteor, in the block of ice, in the Keeper's net and worn out on a trampoline. The last two sheets also have the Keeper laughing with an arm held out for his net, and a balloon with its air going. `oops_c` is her worn out: one large figure on a sheet of its own, with a close-up of her face, `raw/oops_face_ref.png`, as its first reference. Her two hands were painted on the wrong arms, and `tools/hands.mjs` puts that right as the sheet is cut. Upside-down faces come out scrambled, so no pose asks for one. `node art/build.mjs oops` finds each piece as the shape round a point on its sheet (`OOPS` in `build.mjs`; a repainted sheet needs its points measured again) and makes the masks that give her the colours she wears.

All six sheets are on magenta: `MODEL=gpt-6.2-sol EFFORT=medium art/generate.sh <names>`. The seesaw, the launcher, the hoop, the rock, the hail and the net are the game's own pictures. `./gradlew :desktopApp:snapshots -Ponly=oops` draws all eight at eight moments each (`oops_scenes.png`) and the whole card on five screens; `-Ponly=oops:Seesaw` draws one scene large, from start to end, twelve frames to a sheet.

## Lightning (`charge_arcs`)

Eight electric arcs painted as light on pure black, in 2 rows of 4 (the prompt has a `.nostyle` file: it is meant to look like a photograph of a discharge, not like the storybook art). `node art/build.mjs charge` turns black into transparency (a pixel's opacity is its brightness), deepens the faint outer glow toward amber so an arc keeps an edge against a pale sky, and writes `charge_arc_0` to `charge_arc_7`. `drawCharge` in `Renderer.kt` plays them over her while she holds a charged bounce.
