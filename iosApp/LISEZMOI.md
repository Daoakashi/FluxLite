# FluxLite pour iPhone et iPad

FluxLite iOS et FluxLite Android sont **la même application** : écrans, logique, connexion au PC Flux, alarme…
sont écrits une seule fois en Kotlin (Compose Multiplatform, dossier `app/src/commonMain`). Chaque nouveauté
arrive donc sur les deux.

Ce dossier contient la petite appli Swift qui fournit à iOS ce qui lui est propre (`iosApp/`) :

| Fichier | Rôle |
|---|---|
| `FluxLiteApp.swift` | point d'entrée, liens `fluxlite://`, notifications |
| `NatifIos.swift` | pont vers le code Kotlin (protocole `Natif`) |
| `Reseau.swift` | HTTPS (URLSession) ; la clé du PC Flux est vérifiée par le code Kotlin |
| `PontRelais.swift` | accès 4G par le relais du serveur Flux (WebSocket), comme `PontWs.java` sur Android |
| `LecteurQr.swift` | lecture du QR code d'appairage |
| `Coffre.swift` | jeton de session chiffré, clé dans le trousseau iOS |
| `Sons.swift` | bips des délais et sirène de l'alarme |

## Compiler

Il faut un Mac (Xcode 16+) **ou** GitHub Actions :

- **Sans Mac** : onglet *Actions › FluxLite iOS › Run workflow*. Le robot compile sur un Mac de GitHub, lance
  l'appli dans les simulateurs iPhone et iPad et garde des captures d'écran (artefact `fluxlite-ios`).
- **Avec un Mac** : `brew install xcodegen`, puis dans ce dossier `xcodegen` et ouvrir `FluxLite.xcodeproj`.

## Publier sur TestFlight

1. Prendre un compte **Apple Developer** (99 €/an) : developer.apple.com.
2. Dans **App Store Connect**, créer l'appli : identifiant de lot `com.daoakashi.fluxlite`, nom « FluxLite ».
3. Créer une **clé d'API** (Utilisateurs et accès › Intégrations › Clés, rôle *Admin*) et mettre dans les secrets
   GitHub du dépôt : `APPLE_TEAM_ID`, `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_KEY_P8` (contenu du fichier .p8).
4. *Actions › Publier FluxLite iOS (TestFlight) › Run workflow*. La version apparaît dans TestFlight après
   la vérification d'Apple (quelques minutes à un jour) ; invitez les testeurs par lien public.

## Différences avec Android

- **Alertes appli fermée** : iOS met les applis en pause en arrière-plan. Les alertes arrivent quand FluxLite
  est ouvert. Pour les recevoir appli fermée, il faudra des **notifications push Apple** envoyées par le serveur
  Flux (Cloudflare), ce qui demande le compte Apple Developer.
- **Mises à jour** : par TestFlight / App Store (pas de fichier à télécharger comme l'APK Android).
- **Captures d'écran** : iOS ne permet pas de les bloquer.
- **Paysage forcé** dans la vidéo plein écran : l'iPhone suit sa propre rotation.
