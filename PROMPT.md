# Build "Ludo P2P": Android Ludo for 2 to 4 friends, phone to phone, no backend

## What I want

A native Android Ludo game that 2 to 4 friends anywhere on the internet play together, each on their own phone. No accounts, no backend, nothing for me to host. It is the sibling of my carrom game at `/home/ankit705yadav/Projects/carrom`, which already does this for two players, and I want it built the same way: same stack, same module layout, same habit of proving things with tests.

This folder is empty apart from this brief. It is a native Android project in Kotlin. Nothing here is a web app, so ignore any suggestion to scaffold or deploy one.

Three ways to play, as in carrom:

- **Create game** makes an invite to send through any chat app. A lobby shows who has joined, and the host starts once 2 to 4 people are seated.
- **Join game** takes the pasted invite, or a tapped `ludo://join/...` link.
- **Pass and play** puts 2 to 4 people on one phone with no network.

There are no computer opponents in the app.

## Read carrom first

Before writing anything, read the carrom project end to end, `README.md` first. It is about 6,800 lines of Kotlin and it is the reference for the stack, the structure and the level of finish. What to take from where:

- **Build files** (`gradle/libs.versions.toml`, `settings.gradle.kts`, the root and module `build.gradle.kts`, `gradle.properties`, `mise.toml`, `.gitignore`, the Gradle wrapper). Copy and rename. These exact versions build on this machine: AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00, iroh 2.0.0, Gradle 9.9.4, compileSdk 37.2, minSdk 26, targetSdk 36, JVM target 21. Keep them; do not substitute versions from memory. Note how iroh is wired to avoid two copies of JNA: `compileOnly` of the JVM artifact in `:net`, the Android artifact in `:app`, the JVM artifact in `:peer`.
- **`net/src/main/kotlin/carrom/net/IrohTransport.kt`.** This is the only trustworthy source for the iroh 2.0.0 Kotlin API, so take the calls from it and do not guess others. It also holds lessons already paid for: length-prefixed frames on one two-way stream, the greeting frame, the heartbeat and silence timeout, redial with backoff and a lookup by ID on every fourth try, an invite without direct addresses, one endpoint per key at a time, and `pause()` for the background.
- **`core/.../net/Transport.kt`, `MemoryTransport.kt`, `Protocol.kt`.** The transport is an interface so the whole conversation can be tested without a network. Messages are JSON through kotlinx.serialization. Every value that arrives from another device is checked before it is used.
- **`core/.../match/MatchSession.kt` and `core/src/test/.../ProtocolTest.kt`.** Session logic in plain Kotlin, a sync on every connect, the version handshake, counters for repairs and refused messages, and the style of test: drops, reconnects, garbage, out-of-turn messages.
- **`core/.../rules/GameState.kt`, `core/.../match/DeterminismCheck.kt`, `app/src/androidTest/.../DeviceDeterminismTest.kt`.** State as plain data with an FNV-1a hash that devices compare, and a golden value from a long seeded run that must come out the same on the build machine and on a device.
- **`app/.../AppViewModel.kt`, `MainActivity.kt`, `CarromApp.kt`, `data/*`, `game/GameController.kt`, `game/GameLoop.kt`.** The app's shape: one activity, a `Screen` enum, one controller per match, the identity key and the saved match in SharedPreferences, invite parsing, the 15 second grace period in the background, the network-change callback, and the debug-only launch extras that make the app play itself and log `*_TEST` lines.
- **`app/.../ui/Theme.kt`, `ui/Widgets.kt`, `game/BoardCanvas.kt`, `audio/Sfx.kt`.** Everything is drawn in Compose Canvas, the fonts are system fonts and the sounds are synthesized at startup, so the app ships no image, font or audio files.
- **`peer/.../Main.kt` and `scripts/two-device-test.sh`.** A player with no screen that runs in a terminal, and a script that plays a real network game and checks every side holds the same state, through a spell in the background and a kill and restart.

Do not read, copy or reuse carrom's `release.jks` or `keystore.properties`. Wire the same optional release signing into `app/build.gradle.kts` and leave the key to me.

## Where Ludo differs from carrom

Carrom links exactly two phones and has no randomness. Ludo needs up to four phones and a die that nobody can rig. Those two things are the real work, so here is the design I want.

### The table: the host's phone is the hub

- Each guest holds one connection, to the host. Guests never connect to each other. Extend the transport so the host's endpoint keeps one session per guest, up to three, keyed by the guest's endpoint ID. A guest that reconnects replaces only its own old session.
- The host puts the game in order. Guests send requests. The host checks each against the rules, applies it, gives it the next sequence number and sends it to everyone with the hash of the state it leaves. Every phone applies the event through the same pure rules code and compares the hash. Guests check too: an event from the host that breaks the rules is refused, counted and shown, never applied.
- Catching up is simple because the whole state is a few hundred bytes. On every connect a guest says hello with its rules version, its name, the last sequence number it applied and its hash, and the host answers with the full table and state. A gap in sequence numbers is handled the same way. If a guest's hash ever differs from the host's it takes the host's state and counts a repair, shown in the connection details as in carrom. In testing that count must stay at zero.
- Admission. In the lobby anyone with the invite may join until four seats are taken. When the host starts, the roster is fixed as seat to endpoint ID. From then on only those devices are let in, each back into its own seat. Anyone else is refused with a reason their screen can show: the game is full, or it has already started. Phones on different rules versions say so and do not play, which is carrom's `SIM_VERSION` idea under the name `RULES_VERSION`.
- Waiting. Nothing ever plays a missing player's turn. Play carries on among the players who are present until the turn reaches someone who is away, and then the table waits and says who it is waiting for. If the host is away nothing can move, and the guests' screens say they are waiting for the host. Every phone saves the state after every event, so anyone, the host included, can be killed and come back to the same position. The invite stays good because the identity key is kept.
- Leaving on purpose is different from dropping out. A player who taps Leave and confirms tells the host, and that seat is retired: its tokens come off the board, it is skipped, and it takes last place. This is so the others are not stuck forever. The host can retire the seat of a player who is away, from the player list, after a confirm. If the host leaves on purpose the game ends for everyone and their screens say so. If only one seat is still playing, that player wins.
- Play again. When a game is over, a new one starts once everyone still seated has asked for it. The first turn moves on one seat each game.
- Names. Each player types a short name once, kept on the phone. It travels in the hello and is treated like anything else from another device: trimmed, capped at 12 characters, control characters removed.

### Dice nobody can rig

The property I want: no single phone can choose a roll, see one coming, or roll again for a better number. Each roll is made by two phones, each giving half:

1. The roller makes 32 random bytes, `secret`, from `SecureRandom`, saves them to disk with the roll number, and only then sends `commit = SHA-256(secret)`.
2. The witness makes 32 random bytes, `nonce`, only after it has the commit. The witness is the host, unless the host is rolling, in which case it is the first connected guest after the host in seat order.
3. The roller reveals `secret` only after it has the nonce.
4. The die is `1 + (the first 8 bytes of SHA-256(secret ‖ nonce ‖ matchId ‖ rollNumber), as an unsigned integer, mod 6)`.

The host sends commit, nonce and reveal to everyone as ordinary numbered events, in that order, and names the witness in the first of them. Every phone checks that the reveal hashes to the commit it was shown earlier and works the die out for itself. The roller also checks that the secret and nonce in the result are the ones it made and was given. The witness checks the nonce is its own.

Three things close the obvious holes:

- One commit per roll number. A second, different commit for the same roll is refused.
- A roll in flight is part of the saved, synced state. A roller who drops or kills the app in the middle of a roll comes back to the same roll, the same secret and the same die.
- The witness for a roll can only be replaced if that phone is disconnected. A phone that sees itself replaced while it is connected treats that as a failed check.

A failed dice check is never repaired quietly. That phone stops playing on, says the dice check failed, and counts it in the connection details.

One limit to state plainly in the README: a phone that was away takes the host's state when it returns and cannot check the rolls it missed. The guarantee covers phones that are connected, and assumes the roller and the witness are not working together.

In pass and play there is one phone and nobody to cheat, so rolls come straight from `SecureRandom`. Online, the exchange takes a few hundred milliseconds over a relay: start the die tumbling on the tap and land it when the number arrives.

### The rules, fixed

Keep the rules in one place in `core` so I can add house-rule switches later. Build no switches now.

The board is the standard cross: a loop of 52 squares, and for each of four colours a yard, a start square, a home column of five squares, and the shared centre. Seats go clockwise and start squares are 13 apart. Hold each token as its progress along its own route: -1 in the yard, 0 on its start square, 0 to 50 on the loop, 51 to 55 in its home column, 56 home. One table in `core` maps seat and progress to a cell on the 15 by 15 grid, and both the rules and the drawing use it. The safe squares are the four start squares and the four star squares, each eight steps after a start square.

1. 2 to 4 players, four tokens each. Seats are given in the order people join, and two players sit opposite each other. The host has the first turn of the first game.
2. A turn is one roll, then one move of one token by exactly the number rolled.
3. A token leaves the yard only on a 6, onto its start square.
4. Landing on a square that is not safe sends every opposing token on it back to its yard. On a safe square nothing is captured and any colours share. There are no blocks: tokens pass and share freely.
5. A token needs the exact number to get home. One that would overshoot cannot move.
6. A 6, a capture, or getting a token home earns another roll. One extra roll per move, however many of those happened.
7. A third 6 in a row is void: no move, and the turn passes.
8. If a move can be made it must be. With no legal move the turn passes by itself once the die has been seen. With exactly one distinct legal move it is played automatically after a short pause.
9. A player with all four tokens home takes the next place and is skipped from then on. The game ends when only one player still has tokens out. With two players it ends when the first finishes.

There is no physics here, so use integers throughout and keep animation out of the rules.

## The app

- **Screens.** Home, Join, How to play, Lobby, Game, and a result with the places and Play again. The lobby shows the invite with Share and Copy, the players seated so far, and Start for the host once two are in. Guests see the same list and that they are waiting for the host.
- **Board.** Drawn in Compose Canvas and turned so your own yard is at the bottom left. In pass and play it stays put.
- **Playing.** Tap the die to roll. Tokens that can move pulse; tap one to move it. Tokens sharing a square are drawn so each can be seen and counted, and a tap on a stack picks one that can move.
- **Motion.** Tokens hop square by square, a captured token slides back to its yard, the die tumbles. The state changes at once and the animation is only a view of it, queued, and it hurries when events arrive faster than they can be shown, as carrom's replay does when it is behind.
- **Around the board.** Each player's name, colour, tokens home and whether they are away. One line saying whose turn it is or who the table is waiting for. Tapping the connection word shows, per player, direct or relayed and the delay, plus repairs, refused messages and dice checks failed.
- **Sound and touch.** Synthesized as in carrom: the die rattling, a token hop, a capture, a token home, a win. A buzz when the turn comes to you.
- **Look.** Its own identity, in the same family as carrom: a dark table, the board as the bright thing on it, condensed bold lettering, plain sentences. Four player colours that read clearly against each other, each with its own mark so colour is never the only cue. Make it original. Do not imitate the art, layout or sounds of any existing Ludo app.
- **Names.** App name "Ludo P2P", application ID `app.ludo.p2p`, link `ludo://join/<ticket>`, ALPN `ludo-p2p/1`, test log tag `LUDO_TEST`.

## How I will know it works

- **`./gradlew :core:test`**
  - Rules: a case for every rule above and its edges. Three 6s, the exact number home, no capture on a safe square, one extra roll when a 6 also captures, finishing order with 2, 3 and 4 players, a retired seat.
  - Dice: the honest exchange, every cheating attempt refused (a second commit, a reveal that does not match, a nonce swapped by the host, a witness replaced while connected), the same die after a reconnect in the middle of a roll, and an even spread over many rolls.
  - Protocol, over an in-memory hub with 2, 3 and 4 parties: joining, starting, a whole game staying in step, a guest and the host each dropping and returning at every phase including mid-roll, a stranger refused after the start, out-of-turn and illegal requests refused, garbage ignored, different rules versions, play again, leaving.
  - Thousands of seeded games played by a test bot, each reaching a finish with the invariants holding, and a golden value folded from the hashes of a fixed run.
- **`./gradlew :app:connectedDebugAndroidTest`** gets the same golden value on a device.
- **`peer`**, the terminal player, takes its turns with the test bot and prints the sequence number and hash after every event. Give it a key file option so a restarted peer returns to its own seat, and flags to misbehave on purpose (`--rules-version N`, `--cheat-dice`) so I can see the app refuse it.
- **`scripts/table-test.sh`**, modelled on carrom's script: the emulator hosts and three terminal players on this computer join, which is a real four-player game over the network. It checks that all four hold the same hash after every event with repairs, refusals and failed dice checks all at zero. Then it sends the app to the background briefly, then for longer than the grace period, then kills and restarts it, and checks everyone agrees again each time. Run it the other way round too, with the computer hosting and the emulator joining.
- **Look at it.** Install on the emulator, play a pass-and-play game through, take a screenshot of every screen and look at each one. A game that passes its tests and looks wrong is not finished.

The test bot exists for tests, the terminal player and the debug self-play only. A release build has no way to reach it.

## This machine

- JDK: `export JAVA_HOME=/home/ankit705yadav/.local/share/mise/installs/java/temurin-25` before `./gradlew`. The default Java here is 27, which is newer than Gradle is tested against.
- Android SDK at `~/Android/Sdk`, adb at `~/Android/Sdk/platform-tools/adb`.
- Emulator: my AVD is `QV_Pixel_API36`. If it is not already running, start it with `-read-only -no-snapshot -no-boot-anim -gpu host` so my AVD is not changed. Read-only means installed apps are gone after a restart, so reinstall the debug APK each time.
- Memory is tight with the emulator and Gradle both up. Run `./gradlew --stop` after builds. Two temurin-17 Java processes are mine; leave them alone.
- My phone is usually not attached. I install builds on it myself.

## How to work

- Start by telling me, briefly, your plan and anything in this brief you think is wrong or missing. After that make reasonable choices yourself and record them in the README.
- Build in this order, so each stage is proven before the next leans on it:
  1. A project skeleton that builds an empty app.
  2. `core`: board, rules, state and hash, with tests.
  3. `core`: dice and the host and guest sessions over the in-memory hub, with tests.
  4. `net` and `peer`: the hub transport on iroh, until four terminal players finish a game against each other over the real network.
  5. `app`: pass and play complete, with drawing, touch, motion and sound.
  6. `app` online: lobby, invites, saving and resuming, background and return.
  7. `scripts/table-test.sh` passing on the emulator.
  8. A README in carrom's style: how to start a game with friends, what "no servers" means here, building, how it is put together, tests, known limits.
- Keep going until all of it is done and checked. Do not stop after a stage to ask whether to continue.
- Write comments and on-screen text the way carrom does: plain sentences that say why.
- Finish with what was built, what you ran and what it printed, and what could not be checked here, such as a real ARM phone or two phones on different networks.
