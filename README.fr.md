# One UI Auto

[English](README.md)

Une interface complète pour Android Auto, dessinée avec Jetpack Compose, dans l'esprit de One UI : la carte, la musique, les appels, les messages et la météo, avec une encoche en bas d'où sortent les appels et les messages.

![Accueil](docs/accueil.webp)

| Un message | Un appel entrant |
| --- | --- |
| ![Message](docs/message.webp) | ![Appel entrant](docs/appel.webp) |
| **Mode clair** | **Musique** |
| ![Mode clair](docs/jour.webp) | ![Musique](docs/musique.webp) |
| **Appels** | |
| ![Appels](docs/appels.webp) | |

*L'accueil, le message, l'appel entrant et le mode clair ont été pris dans le vrai Android Auto, avec le simulateur de Google. Le message, l'appel et la position sont simulés ; les écrans Musique et Appels utilisent des données d'exemple.*

L'appli du téléphone :

| Accueil | Fonds d'écran | Applis de l'encoche | Mode clair |
| --- | --- | --- | --- |
| ![Accueil](docs/telephone-accueil.webp) | ![Fonds d'écran](docs/telephone-fonds.webp) | ![Applis de l'encoche](docs/telephone-encoche.webp) | ![Mode clair](docs/telephone-clair.webp) |

## Avant d'installer

- **Il faut le root** et un gestionnaire de modules Xposed (LSPosed ou Vector).
- Développé pour **Android Auto 18.2** (18.2.664614 et 18.2.664624). Le module s'appuie sur des noms internes qui changent : une autre version peut ne pas marcher du tout.
- Testé sur un Galaxy S26 Ultra avec le simulateur de Google (Desktop Head Unit). **Jamais testé dans une vraie voiture.**
- L'interface est en français seulement.
- Projet expérimental, sans aucune garantie. Fais tes réglages à l'arrêt et garde les yeux sur la route.

## Comment ça marche

Un seul APK fait les deux :

- `dev/izer/oneuiauto` : le module Xposed, chargé dans Android Auto. Il fait le « câble » : Android Auto garde la connexion avec la voiture et lui transmet nos images et ses appuis. L'appli de Google n'est ni modifiée sur le disque ni redistribuée.
- `com/oneui/auto` : l'appli. Elle dessine tout ce qu'on voit dans la voiture (`voiture/`) et contient les réglages sur le téléphone (`telephone/`).

## Compiler

JDK 21 et le SDK Android 37 :

```sh
./gradlew :app:assembleRelease
```

Installe l'APK, active One UI Auto pour Android Auto dans LSPosed ou Vector, donne les autorisations demandées par l'appli, puis force l'arrêt d'Android Auto.

L'écran s'essaie aussi sans root ni voiture, avec la version de test :

```sh
adb shell am start -n com.oneui.auto/.ApercuActivity --es taille 1280x720@160 --es ecran Musique
```

## Vie privée

L'appli lit les notifications, les contacts et le journal d'appels pour les afficher. Rien n'est envoyé à l'auteur, il n'y a ni statistiques ni publicité. Internet sert à :

- la météo, éteinte par défaut : la position est arrondie à 0,1° avant d'être envoyée à Open-Meteo et au service du téléphone qui trouve le nom de la ville ;
- les vignettes dont l'adresse est donnée par ton lecteur de musique.

La dictée passe par le service de reconnaissance vocale du téléphone.

## Licence

[Apache 2.0](LICENSE). Les éléments repris d'autres projets sont listés dans [NOTICE](NOTICE).

Projet indépendant, sans lien avec Samsung ni Google. One UI est une marque de Samsung ; Android Auto, Google Maps et Waze sont des marques de Google.
