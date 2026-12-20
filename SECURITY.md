# Torus Browser security

This page explains how Torus Browser protects you while you browse, in plain terms, with pointers to the code so anyone can check it.

## The web engine

Pages are shown by **GeckoView**, Mozilla's browser engine, pinned to one exact version in `app/build.gradle.kts`. Torus Browser adds its own controls around it; it does not change how Gecko renders or isolates pages.

## What Torus Browser protects against

- **Adverts, trackers and harmful sites.** Shields+ blocks requests that match its bundled lists (advert, tracker, malware, phishing and annoyance lists) before they load (`app/src/main/assets/shields/`, `engine/Engine.kt`).
- **Pop-up adverts.** Pop-ups that match the lists or open without a tap are blocked, with "Allow once" when you want one.
- **Your browsing being seen on the network.** Tor tabs send traffic through the Tor network using Tor from the Guardian Project (`app/libs/tor-android-*.aar`). Normal tabs can use encrypted DNS.
- **Someone picking up your phone.** An optional fingerprint or screen-lock check guards the app, private and Tor tabs leave no history, and Burn clears browsing data.
- **Leaks through the system.** Private screens are hidden from screenshots and the recent-apps preview, the keyboard is asked not to learn what you type in private and Tor tabs, and Android backup is switched off.

## What goes online

Only the sites you visit, the search engine you choose and the DNS provider you pick. The update check reads torusapps.com's app list and checks its Ed25519 signature before trusting it (`torus/TorusLinks.kt`). The optional on-device assistant downloads its model only if you choose one; questions you ask it stay on the phone. No account, adverts, analytics or crash reporting.

## Permissions

Internet for browsing. Camera, microphone and location are used only when a site asks and you allow it. Notifications and a foreground service keep media playing in the background. Fingerprint is optional.

## Check the APK matches this code

Every release is checked automatically: the **Verify release** workflow builds Torus Browser from this source and compares every file inside the published APK with its own build. The only files allowed to differ are the signature files, which only the original signing key can make, and Android's start-up speed hints in `assets/dexopt/`, which the build tools write slightly differently on each machine. You can run the same check yourself with `.github/verify_apk.py`.

## Reporting a problem

If you find a security problem, please email **hello@torusapps.com** with "Torus Browser security" in the subject, rather than opening a public issue. Reports are read by the developer, and confirmed issues are fixed and credited (with your permission) on torusapps.com.
