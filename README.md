# One UI Auto

[Français](README.fr.md)

A full replacement interface for Android Auto, drawn with Jetpack Compose in the spirit of One UI: map, music, calls, messages and weather, with a notch at the bottom that calls and messages slide out of.

![Home](docs/accueil.webp)

| A message | An incoming call |
| --- | --- |
| ![Message](docs/message.webp) | ![Incoming call](docs/appel.webp) |
| **Light mode** | **Music** |
| ![Light mode](docs/jour.webp) | ![Music](docs/musique.webp) |
| **Calls** | |
| ![Calls](docs/appels.webp) | |

*The home, message, call and light mode screens were captured in the real Android Auto with the Desktop Head Unit. The message, the call and the location were simulated, and the music and calls screens use sample data.*

The phone app:

| Home | Wallpapers | Notch apps | Light mode |
| --- | --- | --- | --- |
| ![Home](docs/telephone-accueil.webp) | ![Wallpapers](docs/telephone-fonds.webp) | ![Notch apps](docs/telephone-encoche.webp) | ![Light mode](docs/telephone-clair.webp) |

## Before you install

- **Root is required**, along with an Xposed module manager (LSPosed or Vector).
- Built for **Android Auto 18.2** (18.2.664614 and 18.2.664624). The module relies on internal names that change between releases, so other versions may not work at all.
- Tested on a Galaxy S26 Ultra with Google's Desktop Head Unit. **Never tested in a real car.**
- The interface is in French only, and so are the code comments.
- Experimental, with no warranty of any kind. Change settings while parked and keep your eyes on the road.

## How it works

A single APK does both jobs:

- `dev/izer/oneuiauto` is the Xposed module, loaded inside Android Auto. It acts as the "cable": Android Auto keeps its connection to the car and carries our picture out and the touches back. Google's app is neither modified on disk nor redistributed.
- `com/oneui/auto` is the app. It draws everything shown in the car (`voiture/`) and holds the phone settings (`telephone/`).

## Build

JDK 21 and Android SDK 37:

```sh
./gradlew :app:assembleRelease
```

Install the APK, enable One UI Auto for Android Auto in LSPosed or Vector, grant the permissions the app asks for, then force-stop Android Auto.

The debug build can preview the car screen without root or a car:

```sh
adb shell am start -n com.oneui.auto/.ApercuActivity --es taille 1280x720@160 --es ecran Musique
```

## Privacy

The app reads notifications, contacts and the call log in order to display them. Nothing is sent to the author, and there are no analytics or ads. The network is used for:

- weather, off by default: the location is rounded to 0.1° before it is sent to Open-Meteo and to the phone's geocoding service, which finds the town name;
- artwork whose address is supplied by your music player.

Dictation goes through the phone's own speech recognition service.

## License

[Apache 2.0](LICENSE). Work taken from other projects is listed in [NOTICE](NOTICE).

Independent project, not affiliated with Samsung or Google. One UI is a trademark of Samsung; Android Auto, Google Maps and Waze are trademarks of Google.
