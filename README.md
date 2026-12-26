<img src="docs/icon.webp" width="96" alt="The app's icon: a sewn Ludo board, with a yard, a token and a home column in each of the four colours">

# Ludo P2P

Ludo for two to four friends on Android. Everyone plays on their own phone,
anywhere on the internet, phone to phone. There is no account, no backend and
nothing to host.

- **Create game** makes an invite you send through any chat app.
- **Join game** takes the invite a friend sent.
- **Pass and play** puts two to four players on one phone. Lay it between you:
  everyone has a die by their own corner, and only the one whose turn it is has
  it out.

<table>
  <tr>
    <td><img src="docs/screenshots/home.webp" width="230" alt="The home screen, with the cloth folded and stamped Ludo"></td>
    <td><img src="docs/screenshots/game.webp" width="230" alt="A game in play, with rings where each move would land"></td>
    <td><img src="docs/screenshots/win.webp" width="230" alt="The end of a game, with the winner's thread round the cloth"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/pass-and-play.webp" width="230" alt="Four players on one phone, each with a die by their corner"></td>
    <td><img src="docs/screenshots/reactions.webp" width="230" alt="Four players each showing an emoji over their corner"></td>
    <td><img src="docs/screenshots/chat.webp" width="230" alt="The chat open below the board"></td>
  </tr>
</table>

## Install

On each phone, open the
[latest release](https://github.com/ankit705yadav/ludo_P2P/releases/latest),
download the APK and open it.

Android will ask you to allow installing from that source the first time.
It needs Android 8.0 or newer.

## Starting a game with friends

1. One of you taps **Create game**, then **Share invite**, sends the message
   through any chat app, and comes back to the game. For someone beside you,
   tap **Show code** instead.
2. The others tap the link in the message, or point their phone's camera at the
   code. The same invite works for all of them. If the link does nothing, they
   copy the whole message, open the app, tap **Join game** and then **Paste
   invite**.
3. When everyone is listed, whoever made the game taps **Start game**. Nobody
   can join after that. Two players sit opposite each other.

The phone that made the game runs the table, so nothing moves while it is
away. Anyone else can switch apps, lose signal or have the app closed: play
goes on until it is their turn, and then the table waits. The game is saved
after every event, so everyone comes back to the same position, even to the
same roll if one was under way.

**Leave** is different from going away. It is for good: that player's tokens
come off the board, they take the last free place, and the others play on. If
the player who made the game leaves, it ends for everyone. If someone has gone
and is not coming back, the player who made the game can remove them.

Tap the word **Connected** during a game to see how each phone is reached,
directly or through a relay, and whether anything had to be repaired.

The **emoji** at the bottom left shows a reaction over your corner of everyone's
board for a moment, and **Chat** sends a message. Both can also be held: slide to
an emoji, or to one of the lines people say most, and let go to send it. Letting
go anywhere else sends nothing. Your first game with friends shows you how.

Hold the **microphone** to send a voice note of up to 15 seconds. Let go to send
it, or slide to the left to throw it away. A note from someone else plays by
itself, unless your phone is on silent or vibrate, and can be played again from
the chat. The app asks for the microphone the first time you hold it, and
everything else works without.

All of it goes through the phone that made the game, like the moves do, and
nobody outside the table can read or hear it. That phone keeps the last 40
messages in memory for anyone who was away; nothing said is kept on disk, and it
is gone when the app on that phone closes.

A piece standing on a safe square has petals round it for as long as it stands
there: it cannot be sent back.

Phones need versions of the app that play by the same rules, which is any from
0.2.0 on. If they differ, the game says so and does not start. Voice notes need
0.5.0 on the phone that made the game, and an older app shows only that there
was one. Versions before 0.8.0 know six emoji as reactions. Any other reaches
them as a chat message.

### Settings

The gear on the first screen has them, and the loudspeaker in a game has the
first two:

- **Game sounds** on or off.
- **Play voice notes by themselves**, or let them wait to be tapped.
- **Your reactions**: the six emoji that open beside **Chat**. Any emoji can
  take the place of any of them, and choosing one that is already there swaps
  the two.
- **Your lines**: the ones that open when you hold **Chat**, to change, remove or
  add to, up to ten.
- **New versions**: which one you have, and whether to look for newer ones.

### New versions

Once a day, when you open it, the app asks GitHub whether there is a newer
release, and says so on the first screen. **Update** fetches it, checks it
against the checksum GitHub gives, and hands it to Android, which asks you before
installing and refuses anything not signed with the same key. The first time,
Android also wants you to allow Ludo to install apps. **Later** hides that
version for good.

Nothing about you or your games is sent, though GitHub sees the address the
question comes from, as any website does. You can turn it off in the settings.
Versions before 0.6.0 have to be updated by hand.

For whoever makes a release: tag it `vX.Y.Z` and attach exactly one `.apk`.

## The rules it plays

1. Four tokens each. A token leaves the yard only on a 6, onto its start square.
2. A turn is one roll and then one move of one token by exactly that number.
3. Landing on another colour sends every token it has there back to its yard,
   except on the four start squares and the four others with a flower, which are safe.
   There are no blocks: tokens pass and share freely.
4. A 6, a capture, or a token reaching home earns another roll: one, however
   many of those happened. A third 6 in a row counts for nothing and ends the
   turn.
5. Home needs the exact number.
6. If you can move you must. A single possible move is played for you, and
   with none the turn passes.
7. Whoever has all four home takes the next place, without another roll, and
   the others play on until one is left. In the next game the first turn moves
   on one seat.

They are all in `core/src/main/kotlin/ludo/core/rules/Rules.kt`.

## What "no servers" means here

Phones talk to each other, encrypted end to end, using
[iroh](https://www.iroh.computer/). Nothing about a game is stored anywhere but
on the phones. Two pieces of public infrastructure, run by the iroh project and
free to use, help the phones find each other:

- an address lookup, so a phone can be found from the ID in the invite;
- relay servers, which introduce the phones and carry the encrypted traffic
  for pairs of networks where a direct link cannot be made.

Those public relays are rate-limited and come with no uptime promise. That is
fine for games between friends. Anything bigger should run its own; the place
to change that is `bindEndpoint()` in `net/src/main/kotlin/ludo/net/IrohCommon.kt`.

## Why nobody can rig the dice

With no server to roll, each roll is made by two phones, half each:

1. The roller picks 32 random bytes and publishes only their SHA-256.
2. The witness, which is the host's phone, or a guest's when the host is
   rolling, answers with 32 random bytes of its own.
3. The roller opens its half. The die is worked out from a hash of both.

The roller fixed its half before seeing the other, and the witness chose
without knowing the roller's, so neither could steer the number. Every phone
checks every step. Both halves are on disk before they are sent, so closing the
app does not buy a second try. If a check fails, play stops and the app says so.

What this does not cover:

- **Two phones working together.** If the roller and the witness are in league
  they can agree on a number.
- **Rolls made while a phone was away.** On returning it takes the state from
  the host's phone. It checks the last roll if it had a part in it, but not the
  ones it missed.
- **A doctored host that pretends a witness went away** and asks another phone.
  A witness that is still connected notices. One that really was cut off cannot
  tell whether its half had arrived.
- **Refusing to finish.** A doctored phone can stall a roll it does not like.
  It gains nothing: the roll stays the same until it is opened or the player
  is gone.

## Building

You need the Android SDK (platform 37.2, build-tools 36 or newer) and JDK 21
or newer. The project pins JDK 25 in `mise.toml`; with
[mise](https://mise.jdx.dev) installed, `mise install` fetches it. Otherwise
point `JAVA_HOME` at any JDK from 21 up.

```
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
./gradlew :app:assembleRelease -PsplitAbis   # one smaller APK per processor type
```

Most of the download is iroh's native library, once per processor type. A
release leaves out all code nothing uses. What is only found by name while the
app runs has to be listed in `app/keep.pro`, so after changing a library play
the network test with the code as a release has it:

```
BUILD=shrunk scripts/table-test.sh
```

### Signing

Without a key the release build comes out unsigned, and Android will not
install it. To make a key:

```
keytool -genkeypair -keystore release.jks -storetype PKCS12 -alias ludo \
        -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=Ludo P2P"
```

and name it in `keystore.properties` in the project root:

```
storeFile=release.jks
storePassword=...
keyAlias=ludo
keyPassword=...
```

Neither file belongs in version control. **Keep a copy of both somewhere
safe**: Android only updates an installed app with one signed by the same key.

## How it is put together

| Module | What is in it |
|---|---|
| `core` | Plain Kotlin, no Android. The board, the rules, the dice, the messages, and each phone's side of the conversation. |
| `net` | The connections, on top of iroh. Plain Kotlin, so it runs on a computer too. |
| `app` | The Android app: screens, drawing, touch, sound, storage. |
| `peer` | A player with no screen that runs in a terminal, for testing network play. |

The host's phone is the hub: each guest has one connection, to it. Guests ask;
the host checks, applies, numbers and announces each event with a hash of the
state it leaves. Every phone runs the event through the same rules and
compares. A guest refuses an event that breaks the rules, and if its state ever
differs it takes the host's and counts a repair. That count should stay at zero.

On screen, the match and the picture of it are separate. The state changes at
once; `app/.../game/Stage.kt` plays the moves one after another and hurries
when it falls behind. `Scene.kt` adds what is only for the eye, such as the
light, the thread and the die in the air. It follows the stage and is never
waited for, so no effect can slow a game down.

### The cloth

Before Ludo there was chaupar, played on an embroidered cloth and rolled up
afterwards. The app is one such cloth on a dark table, and everything on it is
made by the code in `app/.../look/`. The only files shipped are the lettering, a
recording of a die, and the launcher icon, which the same code sews when you run `scripts/icon.sh`.

- `Fabric.kt` gives every pixel a colour and a height, and then lights it with
  one lamp, up and to the left. It is plain Kotlin, so it looks the same on
  every version of Android and can be tested, and looked at, on a computer.
- `Needle.kt` has the stitches, `Border.kt` the figures along the two ends,
  `ClothPainter.kt` the board, and `Pieces.kt` the pieces, die and table.
- `Studio.kt` turns these into pictures away from the main thread, once, and
  keeps them. While one is being made the cloth lies rolled up on the table.
- `audio/Synth.kt` does the same for sound: each one is worked out from what is
  struck, wood or thread or string, and every note is from one scale. Only the
  die is a recording.
- `Dyes.kt` is the only list of colours. A test holds the four players' dyes
  apart for people who see colour differently.

The border comes from the match and the game number, which every phone at the
table knows, so all of them sew the same one. Anything lasting on the cloth
comes from the state of the match alone, for the same reason.

Names and headings are in [Khand](https://github.com/google/fonts/tree/main/ofl/khand)
by the Indian Type Foundry, under the SIL Open Font License, which ships with
the app in `assets/Khand-OFL.txt`.

### Choices worth knowing about

- The host needs a guest to witness its rolls, so with every guest away the
  table waits even on the host's own turn.
- Players who are away from the lobby when the game starts are left out.
- State is written to disk on the main thread before anything is sent. It
  costs a few milliseconds and is what makes a killed app come back honest.
- The first player to leave places lowest.

### Changing the rules

Two phones on either side of a rule change would disagree, so when you make one:

1. raise `RULES_VERSION` in `GameState.kt`, which makes phones on different
   versions refuse to play each other (do the same if you change a message the
   game waits for; an app passes over messages it does not know);
2. run `./gradlew :core:test` and copy the new value it prints into
   `DeterminismCheck.GOLDEN` in `core/.../match/Bot.kt`;
3. install the new build on every phone.

## Tests

```
./gradlew :core:test                       # rules, dice, and whole tables over a pretend network
./gradlew :app:testDebugUnitTest           # what is drawn is true, the colours, the cloth
./gradlew :app:connectedDebugAndroidTest   # the same fixed games on an attached device
scripts/table-test.sh                      # a real four-player network game; see the top of the script
PEER_HOSTS=1 scripts/table-test.sh         # the same with the computer hosting
scripts/look.sh pictures                   # photographs every screen and state onto one sheet
```

The terminal player can also misbehave on purpose, to see the app refuse it:

```
./gradlew :peer:installDist
peer/build/install/peer/bin/peer join <invite> --name Sly --cheat-dice
peer/build/install/peer/bin/peer join <invite> --rules-version 1
```

Debug builds accept launch options that make the app play by itself, which is
what the script uses. Release builds ignore them.

```
adb shell am start -n app.ludo.p2p/.MainActivity --es test host --ei players 4 --ei events 200 --el seed 7
adb logcat -s LUDO_TEST
```

## Known limits

- The host's phone has to stay on and in the app. Android closes the
  connections of an app that has been in the background for a while.
- The public relays can be slow or briefly unavailable. The game keeps
  retrying and says so.
- A player who taps Leave while offline cannot tell the others. They show as
  away until the host removes them. In the same way, guests who were offline
  when the host left are not told, and see it as away.
- An invite is a link to a page on
  [ankit705yadav.github.io](https://github.com/ankit705yadav/ankit705yadav.github.io).
  Android gives it straight to the app, because that site holds a file naming
  the app and the key it is signed with. An app signed with another key only
  gets the page, and its **Open the game** button. The invite itself is behind
  the `#` in the link, which a browser does not send, so the site never sees it.
  Whoever has the link can join until the game starts.
- An invite stays tied to the phone that made it. If you end a game and create
  another, the old invite leads to the new one.
- No computer opponents and no matchmaking with strangers.

## Licence

Free for anyone to use, change and share, for anything, under the
[MIT licence](LICENSE). Keep the copyright notice with it.

The lettering is not part of that. Khand belongs to the Indian Type Foundry and
comes under the SIL Open Font License, in
[Khand-OFL.txt](app/src/main/assets/Khand-OFL.txt).

The sound of the die is from Casino Audio by [Kenney](https://kenney.nl), who
put it in the public domain (CC0).

The code for the camera is made with [ZXing](https://github.com/zxing/zxing),
under the Apache License 2.0.
