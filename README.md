# The Understudy (Fabric, Minecraft 1.21.11)

Something is watching you. It is learning your part.

**Status: not yet compiled against Minecraft or played.** The game could not be downloaded where this was
written. The stalking, learning, book, save-format and animation code is tested (`coreTest`); the code that
touches Minecraft has only had its names checked against Fabric's mappings and API source.

## Build the jar

**On GitHub (nothing to install)**
1. Make a new repository and upload everything in this folder ("Add file" > "Upload files").
2. Check that `.github/workflows/build.yml` arrived. Hidden folders are sometimes skipped; if it is missing,
   use "Add file" > "Create new file", type that path and paste the file's contents.
3. Open the **Actions** tab. When the run turns green, download `understudy-mod`. Use `understudy-1.0.0.jar`,
   not the `-sources` one.

**On your PC:** install JDK 25, then run `gradlew build`. The jar appears in `build/libs/`.

If the build fails, send back the first lines containing `error:`.

## Install
Needed by **every player and the server**: Fabric Loader, Fabric API, and this jar in `mods/`.
Optional: Simple Voice Chat, Essential. With Essential world hosting, guests need this mod too.

## Why this version and loader
- 1.21.11 has current Fabric builds of both Simple Voice Chat and Essential, and runs on Java 21.
- Fabric is light, and this mod uses **no mixins** and no model library: it hooks Fabric API events and uses
  vanilla model parts, which keeps conflicts with other mods unlikely.

## How it behaves
| Stage | Needs (knowledge, in-game days) | What you may notice |
|---|---|---|
| Unseen | start | Nothing, or a shape very far off |
| Traces | 12, 1 | Footsteps that stop late. Doors open at home |
| Shadow | 30, 2.5 | Tally marks, gifts, breathing, the first book |
| Intimate | 50, 5 | It comes much closer and holds your gaze. New books |
| Hunt | 70, 8 | It attacks when you are alone and it has built up nerve |

A day is 20 minutes of active play (time away from the keyboard does not count).

- One creature per world. It stays with one player, and only moves on after they are offline for 30 minutes
  while someone else is online. It keeps notes on everyone.
- It is saved with the world. Unloading, distance and dimension changes remove only its body.
- It ignores creative and spectator players.
- 1000 health, armour, no knockback, adapts to a repeated weapon, climbs, ignores boats and traps without
  an attacker (lava, falls, suffocation). Hurting it early makes it defend itself.
- When killed it falls, the body stays for good, mites crawl out, and the final book appears.

## Voice chat privacy
With Simple Voice Chat, the server counts how long each player talks. Audio is never decoded, recorded or
stored. Chat messages are only counted. Turn voice counting off with `listen_to_voice_chat=false`.

## Config: `config/understudy.properties` (server side)
`pace` (2 = twice as fast), `evidence`, `block_marks`, `listen_to_voice_chat`, `mite_count`,
`returns_after_days` (0 = stays dead), `attack_damage`.
Tally marks also respect the `mobGriefing` game rule.

## Operator commands (spoilers)
`/understudy status | stage 0-4 | target | summon | book | reset`

## First play test (about 10 minutes, cheats on, survival mode)
1. `/understudy summon`: the model shows, its head follows you, it freezes when you look and slips away.
2. `/understudy stage 4`: it closes in while your back is turned and attacks with a visible wind-up.
3. `/understudy book`: a readable book with your own activity in it.
4. `/kill` skips the death scene. To see it, fight it with a strong sword
   (`/effect give @s strength 600 40`): collapse, body, mites, book.
5. Save, quit, reload: the body stays; a living creature returns.
6. With a second player (dedicated server, or Essential hosting): both see the same poses and movement.
7. With Simple Voice Chat installed: the game starts and the log shows no errors for `understudy`.

## Layout
    src/main/java/dev/understudy/core    plain Java: learning, decisions, book, rig, animation
    src/main/java/dev/understudy/entity  the two creatures
    src/main/java/dev/understudy/world   director, senses, tracking, evidence
    src/main/java/dev/understudy/compat  Simple Voice Chat hook
    src/client                           renderers
    src/coretest                         tests
    tools                                texture, sound and preview generator
