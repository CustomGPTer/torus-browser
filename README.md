<p align="center"><img src="screens/torus-browser-icon.svg" width="96" height="96" alt="Torus Browser icon"></p>

<h1 align="center">Torus Browser</h1>

<p align="center"><b>A private web browser that blocks ads and trackers.</b><br>A free Android app. No adverts, no tracking.</p>

<p align="center"><a href="https://torusapps.com/torus-browser/"><b>Download Torus Browser APK</b></a> &nbsp;·&nbsp; <a href="https://torusapps.com/apps/">All Torus apps</a> &nbsp;·&nbsp; <a href="https://torusapps.com/torus-browser/privacy/">Privacy policy</a></p>

<p align="center"><img src="screens/torus-browser-1.webp" width="220" alt="Torus Browser screen 1"> <img src="screens/torus-browser-2.webp" width="220" alt="Torus Browser screen 2"> <img src="screens/torus-browser-3.webp" width="220" alt="Torus Browser screen 3"></p>

## Open source

Torus Browser is free and open source under the [GNU GPL version 3](LICENSE), with the additional terms in [NOTICE](NOTICE). Anyone can read the code, check what it does and build it themselves.

- **Source code:** the [`TorusBrowser/`](TorusBrowser/) folder.
- **How it is secured:** [SECURITY.md](SECURITY.md) explains what it protects against and how.
- **Every release is checked:** the [Verify release](../../actions/workflows/verify.yml) workflow builds Torus Browser from this code and confirms the published APK matches it file for file (apart from its signature).
- **Forks are welcome,** but they must keep the credit "Based on Torus Browser by Jonathan Jackson – torusapps.com" in their About screen, use their own name and icon, and stay under GPL-3.0.
- **Questions and ideas:** [Torus Apps community](https://github.com/CustomGPTer/torus-community/discussions).

### Build it yourself

JDK 21 and the Android SDK:

```
cd TorusBrowser
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleRelease
python3 ../.github/verify_apk.py TorusBrowser.apk app/build/outputs/apk/release/app-release-unsigned.apk
```

Without the signing files the build is left unsigned. The last line compares your build with an APK downloaded from torusapps.com or the Releases page.

## About Torus Browser

Torus Browser is a private web browser for Android phones and tablets. Shields+ blocks adverts, trackers, malware and cookie banners on every site, sites forget you when you close them, and private tabs and Tor tabs are built in. No account, no adverts of its own and no tracking.

### Shields+

- **Adverts and trackers blocked:** Built on the EasyList, EasyPrivacy and Peter Lowe lists, updated daily on your phone.
- **Cookie banners gone:** Shields+ rejects cookie banners for you, or hides them when it can't.
- **Malware and phishing warnings:** Known bad sites open a warning page first, checked on your phone with no lookups sent anywhere.
- **Clean links:** Tracking codes are taken out of links, and AMP pages open the real page.
- **Per-site control:** Turn Shields+ or JavaScript off for one site in a tap if it doesn't work properly.
- **Three levels:** Standard, Strict (also blocks annoyances) or Off.

### Privacy

- **Forget by default:** A site's cookies and data are deleted when you close its last tab, unless you keep it.
- **Private tabs:** Nothing is kept when you close them, not even in the Privacy Report.
- **Tor tabs:** Pages go through three Tor relays, so sites see a Tor address, not yours. Each site gets its own Tor circuit.
- **Fingerprint protection:** Sites can't recognise your phone by its quirks, such as its screen, fonts and hardware.
- **Total cookie isolation:** Each site keeps its own cookies, so one site can't follow you onto another.
- **HTTPS-only and encrypted DNS:** Pages use encrypted connections, and address lookups go to Quad9 or a provider you choose, encrypted.
- **VPN rule:** Off, warn when your VPN is off, or only browse while your VPN is on.
- **Burn:** Close everything and wipe history, cookies, site data and cache in one tap, from the menu or a quick-settings tile.
- **App lock:** Optional lock with your fingerprint or screen lock, for the whole app or just private tabs.

### Browsing

- **Address bar at the bottom:** Within reach of your thumb, docked to the edge, or move it to the top.
- **Command bar:** Search, open tabs, history and bookmarks from one box.
- **Reader and Listen:** Read just the article, in your choice of theme and size, or have it read aloud.
- **Translate on your phone:** Pages are translated on the phone, not sent off to a translation service.
- **Playlist:** Save videos and music to play later, in the background or picture-in-picture.
- **Password manager:** Saves and fills logins, encrypted with your phone's secure key store.
- **Add-ons:** Firefox add-ons, with a recommended list.
- **Assistant:** An optional AI assistant that runs on your phone. Nothing is sent anywhere.

## Download the Torus Browser APK

- **Official download:** [torusapps.com/torus-browser](https://torusapps.com/torus-browser/), where you confirm you have read the note above before the APK downloads.
- **Needs:** Android 10 or later. **Works on:** phones, tablets, foldables.
- **Updates:** the free [Torus Apps](https://torusapps.com/torusapps/) app installs every Torus app and keeps them up to date.

## Privacy

| Adverts | Trackers | Internet access |
| :---: | :---: | :---: |
| None | None | Yes |

Full details: [privacy policy](https://torusapps.com/torus-browser/privacy/) and [terms of use](https://torusapps.com/torus-browser/terms/).

---

Torus Browser is developed by Jonathan Jackson and is one of the free Android apps at [Torus Apps](https://torusapps.com/), all with no adverts and no tracking. Questions: [hello@torusapps.com](mailto:hello@torusapps.com).

If it's useful to you, you can [buy me a coffee](https://torusapps.com/coffee?from=github). Even one helps, and nothing is ever locked.
