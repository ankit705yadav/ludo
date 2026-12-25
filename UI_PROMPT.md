# Make Ludo P2P beautiful

Ludo P2P works. Now make it a game people pick up because of how it looks and feels. Redesign every screen, the board, the pieces, the die and all the motion, and take it as far as you can. I want someone who sees it across a table to ask what it is.

This is a job about looks. The game underneath is finished and tested, and it must come out exactly as it went in.

## Start here

1. Read `README.md`, then all of `app/src/main/kotlin/app/ludo/p2p/ui/` and `game/`. `PROMPT.md` is the original brief. Where the two disagree about looks, this one wins.
2. Run the app and take a screenshot of every screen before you change anything. Keep them. You will compare against them all the way through.
3. Tell me briefly what you see in them, your plan, and anything here you think is wrong. Then start.

## What is wrong now

The idea is good and the drawing does not deliver it. The code says the board is "a stitched cotton cloth, the kind this game was first played on, spread on an indigo table". What you see is a flat cream rectangle with rounded squares on a flat navy background. Only the dashed lines hint at cloth.

- **Nothing has material.** No weave, thread, light or shadow to speak of. The die, the pieces, the buttons and the cloth all look made of the same plastic.
- **The parts float.** Name plates, die, message line and buttons sit apart in navy space. About a third of the game screen is empty, and nothing ties a player to their side of the board.
- **The pieces are hard to read.** They are 22 dp discs that look like buttons, with a 9 dp mark. Two on one square shrink to about half size and overlap.
- **The path is faint.** Its squares have a contrast of 1.19 to 1 against the cloth.
- **Red and green are close for some players.** Simulated for protanopia their colour difference (CIE76) falls from 95 to 16. Green and blue fall to 18 for tritanopia.
- **Big moments are small.** A capture, a token home and a win get a slide and a sentence. The win is a dark box of text.
- **Every surface is the same.** One corner radius, one filled button, one outlined button, underlined links, and stock Material dialogs.
- **The other screens are leftovers.** The lobby is a list, How to play is a wall of text, chat is three quarters empty and hides the board, and reactions are system emoji from another world.

## The idea: one cloth

Before Ludo there was chaupar, played on an embroidered cloth cross with turned, lacquered pieces, and rolled up when the game was over. Build that, properly.

**The app is one piece of cloth on a dark table, and the match is sewn into it.** The cloth is the same object on every screen: folded on Home, opening in the lobby, flat in play, finished at the end. Players' names are stitched to its edge beside their own corner. Whatever happens in the game happens in thread.

This is where the boldness goes. Everything else stays quiet so that it shows.

### Materials

- **Cloth.** Handwoven cotton with a visible weave, slightly uneven, with a hem and a short fringe at the two ends. The yards and path are dyed or patched, with edges that sit a hair above the ground cloth.
- **Thread.** The only kind of line in the app. Borders, highlights, trails and dividers are running stitch, satin stitch or a knot, with thickness, a twist and a tiny shadow. No plain strokes.
- **Pieces.** Turned lacquered wood seen from straight above: lathe rings, a small highlight, a shadow where it touches the cloth. They must not lean, because in pass and play people look from both sides.
- **Die.** Bone, with inlaid pips and softened edges. A real cube with sides you can see as it turns.
- **Table.** Deep indigo handloom, darker at the edges, with one soft pool of light on the cloth.
- **Light.** One lamp, up and to the left, for everything. If a shadow disagrees with it, that is a bug.

Restraint matters here. Real cloth is mostly plain. If it starts to look like a craft-shop scrapbook, take things away.

### Every match has its own cloth

Generate the embroidery along the border from the match ID and the game number. Every phone at the table already knows both, so all four show the same pattern, and no two games look alike. Build a small family of motifs (vines, fish, birds, diamonds, waves) and combine them by seed. Keep the border low in contrast so it never competes with a piece.

Anything lasting that is sewn into the cloth must come from the match state alone. A phone that was away, or was restarted, has to show the same cloth as the others.

### Colour

Keep the four players and their marks: red diamond, green peak, yellow ring, blue cross. Think of them as natural dyes: madder, leaf green, turmeric, indigo. Adjust the shades until every pair stays at least 25 apart under simulated protanopia, deuteranopia and tritanopia. Write that check as a unit test over the real palette.

Player colours mean a player and nothing else. The blue player must also stay clear against the indigo table, which today is only 2.7 to 1.

### Type

Use **Khand** (Google Fonts, SIL Open Font License) for names, headings and numbers. It is condensed like the current lettering and has Devanagari, so a friend called मीरा looks as considered as one called Meera. Ship only the weights you use, with the licence text. Keep the system face for sentences.

Set the title like a mill stamp: inked onto the cloth, slightly uneven, part of the object and not floating above it. Use sentence case everywhere, with no small labels above headings.

Khand is the only file you may add. Everything else is still drawn or generated in code.

## The game screen

This is most of the job. Start from this layout and improve on it:

```
 Leave                       Connected
 ' ' ' ' ' ' ' ' ' ' ' ' ' ' ' ' ' ' '     fringe
+-------------------------------------+
|  Meera  ▲     ~ border ~     ◎  Sly |    names sewn to the hem
| +---------+   +-+-+-+   +---------+ |
| |         |   | | | |   |         | |
| |  yard   |   | | | |   |  yard   | |
| +---------+   +-+-+-+   +---------+ |
|              the board              |
| +---------+   +-+-+-+   +---------+ |
| |  yard   |   | | | |   |  yard   | |
| +---------+   +-+-+-+   +---------+ |
|  You    ◆     ~ border ~     ✕ Ravi |
+-------------------------------------+
 ' ' ' ' ' ' ' ' ' ' ' ' ' ' ' ' ' ' '
                [ die ]                    in front of whoever rolls
          Tap the die to roll.
      React                    Chat
```

- **Whose turn.** Their corner of the cloth is lit and the die lies in front of them. It should be obvious without reading a word.
- **Which pieces can move.** They stand out from everything else, and a stitched ring marks the square each would land on. Mark it differently if landing there captures. Never suggest which move is best.
- **Shared squares.** Pieces of one colour on one square are always at the same step, so draw them as one pile with a count. Then a square never holds more than four piles. Make each as large as it can be.
- **Tokens home.** Each player's part of the centre is a flower with four petals. Every token that gets home sews one petal, so progress can be read from across the room.
- **Safe squares.** They should look safe: a woven rosette you would not dare land a capture on.
- **Empty seats.** Undyed cloth with faint pencil lines, as if nobody had got round to sewing that corner.
- **Pass and play.** Keep what is there: the die goes to the side of whoever's turn it is, and the far side is turned round to face the players there. It must look equally finished from both sides.

## Motion

Each moment gets one clear physical idea:

| Moment | What happens |
|---|---|
| A match opens | The cloth unrolls across the table, once. Resuming a game skips to it lying flat. |
| The roll | The die is thrown from the player's side, tumbles in three dimensions, bounces and settles on its number. |
| A token moves | It hops square by square and leaves a running stitch behind it in its colour, which is pulled out when the next roll begins. |
| A capture | The thread snaps, the cloth puckers at that square, and the piece is tugged back to its yard. |
| A token gets home | Its petal is sewn, stitch by stitch. |
| The turn passes | The light moves to the next corner and the die goes with it. |
| A win | The winner's thread runs from their corner right round the hem. Then the places appear, sewn on like a label. |
| Someone goes away | Their corner loses its light and their name fades. It comes back when they do. |
| The game ends or you leave | The cloth rolls up. |

Rules for all of it:

- **Do not slow the game down.** `Stage` plays moves in a queue, and nobody can roll until it is empty. No act in that queue may take longer than it does now. Anything longer plays on top without holding up the next roll.
- **The die starts turning before its number exists.** In a network game the number arrives only after two phones have exchanged halves. The tumble has to run for as long as that takes and still land naturally.
- **Keep hurrying.** When events arrive faster than they can be shown, `Stage` speeds up and then jumps. The new effects must do the same and never leave a stray thread behind.
- **Respect the phone's setting.** With animations turned off in Android, pieces and the die go straight to where they belong. `Stage` runs on its own clock and ignores that setting today.
- **Touch.** Add small, distinct vibrations for the die landing, a capture, a token home and your turn. Leave the sounds as they are, but keep them in step with what is seen.

## The other screens

- **Home.** The cloth lies folded with its stamp showing. Create game is clearly the main thing to do. Join game and Pass and play are close at hand without being three identical bars.
- **How many players.** Not a dialog with three buttons. Show the cloth and let people see two, three or four corners dyed as they choose.
- **Lobby.** The cloth is half open. Each friend who joins has their name sewn onto the hem as you watch. Colours are only given out at Start, so do not show them earlier. When the host taps Start, the dye soaks into the corners and the cloth opens fully. Share invite stays the biggest thing on the screen until someone joins.
- **Join.** Pasting an invite is the one big action. Typing it is there for those who need it, and out of the way.
- **How to play.** Show the rules on small live pieces of the real board: a token coming out on a 6, a capture, a safe square, the exact roll home. One short sentence each.
- **Chat.** It rises from the bottom and leaves the board in sight, so a move or a reaction is never missed. With the keyboard up, still show whose turn it is.
- **Reactions.** Draw the six faces yourself as embroidered patches: thumbs up, clapping, laughing, surprised, crying, angry. Keep their order, because phones send each other the position. They should feel stuck onto the cloth and then peeled off.
- **Result.** The finished cloth is the picture. Places are sewn beneath it, with Play again as the main action.
- **Everything else.** Leaving, removing a player, naming yourself, connecting, reconnecting, being turned away, and a failed dice check all belong to the same world. Replace the stock dialogs. Bad news stays plain and readable, and says what to do next.
- **Icon and launch.** A new adaptive icon from the same cloth, with the single-colour layer that themed icons need (there is none now). The launch screen should lead into Home without a jump.

## What must not change

- `core`, `net` and `peer`. When you finish, `git diff --stat 68fca26 -- core net peer` prints nothing. A phone with the new look must play a phone running 0.2.1.
- The rules, the dice, the saved game, the invites, and what the connection details report.
- The wording of buttons, unless a word is wrong. The README and How to play refer to them.
- Accessibility that exists: the board's spoken description, its move actions, the spoken chat and reactions. Every new control needs the same care.
- The launch options and `LUDO_TEST` log lines that `scripts/table-test.sh` uses.
- A release build still has no way to reach the test bot, nor anything you add for testing.

## Stay away from

- The look of existing Ludo apps: glossy plastic, cartoon crowns, gold coins, sunburst backgrounds, bubble letters.
- Confetti, sparkles, neon, glass blur, gradients used as decoration, and things that wobble while nobody is touching them.
- The same rounded box for everything. If two things do different jobs, they should not have the same shape.
- Detail that only looks good zoomed in. If it turns to noise on a phone, remove it.

## Quality bar

- **Readable at a glance.** Shrink a screenshot of a busy game to 270 pixels wide. You should still be able to tell whose turn it is, which pieces can move, and where every colour stands.
- **Contrast.** Text is at least 4.5 to 1 against the lightest and darkest cloth or table it actually sits on. Large type, marks and pieces are at least 3 to 1.
- **Sizes.** It works at 360 x 640 dp, 411 x 914 dp and on a tablet, with text at 100%, 130% and 200%. Android 16 ignores the portrait lock on large screens for apps like this one, so it has to hold up in landscape there. On a small phone the board stays as large as it can and nothing important is cut off.
- **Touch.** Controls are at least 48 dp.
- **Speed.** Record frame times with `dumpsys gfxinfo` before you start, on the emulator. At the end they must be no worse in the same scene. Draw the cloth once into a bitmap and reuse it. Make it away from the main thread, so opening a game never stutters.
- **Battery.** `GameController.onFrame` makes the board redraw on every frame even when nothing moves. When nothing is moving, nothing should be drawn.
- **Old phones.** Android 8 is still supported. Effects that need a newer version need a plain version that also looks finished.

## How to work

1. **Set up a way to look.** Add a debug-only launch option that opens any screen in a fixed state, and `scripts/look.sh`, which photographs them all into one contact sheet. Include awkward states: a square with all four colours, piles of four, three tokens home, a capture about to happen, long names, Hindi names, an away player, a win, a dice failure, the smallest screen, the largest text.
2. **Finish one screen first.** Take the game screen in the middle of a match to final quality: cloth, thread, pieces, die, names, light. **Then stop once, show me the before and after, and wait for my answer.** Taste is the one thing you cannot test. If I say to change direction, do it before anything else is built on it.
3. **Then do the rest without stopping:** motion, pass and play, lobby and home, the other screens, icon and launch.
4. **Criticise your own work.** At the end of each stage, look at the contact sheet and write down the three weakest things in it. Fix them and look again. Do this at least twice per stage. For motion, record the screen and look at the frames one after another, because a still will not show a bad landing.
5. **At the very end, remove something.** Find the decoration that adds least and take it out.

Split `GameScreen.kt` as you go, since it is already over 600 lines. Give the cloth, thread, pieces and die a file each, and put colours, type and timings in one place. Write comments the way the rest of the code does: plain sentences that say why.

## Proving it still works

- `./gradlew :core:test :app:testDebugUnitTest`, with new tests for the palette, for the same match always giving the same cloth, and for effects ending clean when `Stage` hurries or jumps.
- `./gradlew :app:connectedDebugAndroidTest`.
- `scripts/table-test.sh`, both ways round, ending in PASS.
- A game against the 0.2.1 terminal player built from commit `68fca26`.
- A pass and play game played by touch from Home to the result, from both sides.
- `./gradlew :app:assembleRelease`, and that build opened on the emulator.

## This machine

- `export JAVA_HOME=/home/ankit705yadav/.local/share/mise/installs/java/temurin-25` before `./gradlew`. Run `./gradlew --stop` after builds.
- Memory is short. Do not start a second emulator while one is running.
- **I use the same emulator for other projects, often at the same time.** Before each use, check that nothing else is driving it (`pgrep -af 'adb .*emulator|am instrument'`) and wait for a quiet gap. Install and clear only `app.ludo.p2p`. Put back any screen size, text size or animation setting you change, and bring my app back to the front when you are done.
- If none is running, start `QV_Pixel_API36` with `-read-only -no-snapshot -no-boot-anim -gpu host`.
- Never print, copy or commit `release.jks` or `keystore.properties`.
- Work on a branch called `new-look`. Commit at the end of each stage. Do not push, publish a release or send builds anywhere until I ask.

## When you are done

Update the README where it describes the look, the structure or the tests. Then show me the old and new contact sheets side by side, and tell me what you ran and what it printed, what you removed, the three things you would still improve, and what could not be checked here: a real phone's speed, how the vibrations feel, and Android 8.
