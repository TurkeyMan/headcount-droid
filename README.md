# Headcount Android App

The Android client for [Headcount Serve](https://github.com/TurkeyMan/headcount). It is a first scaffold: the phone design runs on a sample company or on a company read from a real Serve.

## Run it

Open this folder in Android Studio and run the `app` configuration. From a shell, with `JAVA_HOME` set to a JDK 17 or newer (Android Studio's `jbr` works):

```sh
./gradlew :core:test          # unit tests, on the JVM
./gradlew :app:installDebug   # build and install on a connected device or emulator
```

On the first screen, choose **Open the sample company**, where nothing is real or saved, or enter a Serve's address, sign in and choose a company.

For a Serve on the internet its name is enough, such as `headcount.example.com`: the web client at that name says which port its Serve answers on, and the app asks it. An address typed with its port is used as typed.

### A Serve on your computer

Serve answers only to the host names it is bound to, so the emulator's `10.0.2.2` is refused. Forward the port and use the device's own loopback:

```sh
adb reverse tcp:4780 tcp:4780
```

Then enter `localhost:4780`. Plain HTTP is accepted only for `localhost` and `127.0.0.1`, and only in debug builds. Any other Serve must be reached over HTTPS.

### What a Serve company shows

The team, what waits on you, your chats, open tickets and the knowledge base are read from Serve and asked for again every five seconds while the app is on screen; an open chat every three. When Serve stops answering, the last picture stays and the top bar says it is not current.

- Opening a chat marks it read, because Serve records that when it sends the messages.
- Serve gives no unread count per chat or person, so the app counts them: the posts a chat has now, less those it had when it was last being read. What was read is kept on the phone between runs.
- What is new is listed under Attention, from open decisions and unread notices. A notice of a post leaves the list once its chat has been read.
- Sending a message and answering a decision are sent once. If the reply is lost the app reports a failure although Serve may have taken the change.

## Releases

Pushing a tag such as `v0.1.0` builds that version and publishes a GitHub release with the APK attached. The version is the tag without its `v`.

A release is signed with the project's own key, so each version installs over the last. The key is not in the repository. It is given to the build as four repository secrets:

| Secret | What it holds |
| --- | --- |
| `HEADCOUNT_KEYSTORE` | The keystore file, in base64 |
| `HEADCOUNT_KEYSTORE_PASSWORD` | What opens the keystore |
| `HEADCOUNT_KEY_ALIAS` | The name of the key in it |
| `HEADCOUNT_KEY_PASSWORD` | What opens the key |

Without them a tag still publishes a release, but of a debug build signed with a key made on the runner, which cannot be installed over another build. The release says which it is.

To build a signed release on your own machine, set `HEADCOUNT_KEYSTORE_FILE` to the keystore's path and the last three of those as environment variables, then run `./gradlew :app:assembleRelease`.

A release build reaches a Serve over HTTPS only. Plain HTTP to `localhost` is a debug build's.
## Layout

| Module | What it holds |
| --- | --- |
| `core` | Everything that is not interface, in plain Kotlin with no Android: the model of a company, the `Company` interface, the sample company, and the session with a Serve (status, token sign-in, renewal, sign-out). Tested on the JVM. |
| `app` | The interface in Jetpack Compose, and the Android pieces the core needs from the device, such as keystore storage for a remembered sign-in. |

The split follows the web client's `core` and `app`. `app` depends on `core` and never the reverse, so the interface can be replaced without touching the core. Screens ask a `Company` for everything and do not know whether it is the sample or a Serve.

## The phone design

The web client is a workspace: the left chooses things and the right holds several open views side by side. A phone shows one view at a time, so the same model is laid out differently.

- **Modes** sit on a dark bar at the bottom: Attention, Team, Chats, Tickets, Knowledge. Changing mode never changes what is open.
- **The dock**, above the mode bar, is a row of tabs for the views that are open. It stands in for the web client's columns: several conversations stay in hand, each with its draft, and a mark shows where something new arrived.
- **Tap** a row to show it. **Hold** a row to open it behind what is showing.
- **Back** retraces through views and then to the navigator. It never closes a view or discards a draft. Only the close button does.
- **What waits on you** is in sight from every list, as a strip under the top bar, and on each person's row as a count that goes straight there.
- **References** (`T-1`, `@handle`, `C-1`, `D-1`, `kb:slug`, `#1`) open what they name wherever they appear.
- **A view** has three depths: its bar, a first screen that says what is true now, then sections with history last and folded.
- **A decision** is answered in place: pick a choice, then confirm it.
- **Usage limits** stand under the Team list, one bar per account for its fullest limit. Tap for all of them.

Colours, icons and names follow the web client's design tokens. Sizes differ: anything tapped is at least 48dp high. The scheme follows the phone's light or dark setting and can be set in Settings (tap the company mark).

## Not built yet

- Live updates pushed from Serve in place of asking again, and a record of changes whose outcome is not known.
- Pull request detail, and settings beyond appearance.
- Marking things read, creating tickets and conversations, notifications.
- A signed release build.
