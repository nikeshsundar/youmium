# Youmium

An Android app for watching YouTube, with its own animated design. No account, no ads, no tracking. Your subscriptions,
history and recommendations stay on your phone.

It comes out in steps on the way to 2.0: expect rough edges.

<p>
<img src="docs/youmium/home.jpg" width="190" alt="Home">
<img src="docs/youmium/scroll.jpg" width="190" alt="Home, scrolled">
<img src="docs/youmium/subscriptions.jpg" width="190" alt="Subscriptions">
<img src="docs/youmium/you.jpg" width="190" alt="You">
</p>

*The screens show made-up sample videos.*

## What it does

- Pages take the colour of the video you are looking at, cards turn like a wheel as you scroll, and a tapped video's
  picture flies up into the player
- Background play, picture-in-picture, downloads, jump ahead, up to 4K
- New videos from your subscriptions, with notifications, and a Home that learns on the phone
- Imports your subscriptions and history from Google Takeout's .zip as it is

## The steps

| Version | What it brings |
| --- | --- |
| **0.5** | The new design, the basics above, Google Takeout import |
| **1.0** | **Auto speed:** slow talk and silences play faster, going by the captions |
| **1.5** | **On the go**, a screen of big buttons, and **Shorts in a small window** |
| **2.0** | **Premium, built in:** every benefit on one page, each with its switch |

Fixes come in between, as soon as they are ready. The dates are in [releases/plan.txt](releases/plan.txt).

## Install

Get the APK from [Releases](../../releases). It needs Android 7.1 or newer and a 64-bit ARM phone (most phones).

### Bring your subscriptions

1. On [takeout.google.com](https://takeout.google.com), export only **YouTube and YouTube Music**, as a .zip
2. In Youmium: **You → Import and export → Import from Google Takeout → The .zip from Google**

## Build

Needs JDK 21 and the Android SDK.

```
./gradlew -Parm64=true :android:assembleRelease
```

Set `TUBEHAUS_KEYSTORE`, `TUBEHAUS_KEYSTORE_PASSWORD`, `TUBEHAUS_KEY_ALIAS` and `TUBEHAUS_KEY_PASSWORD` to sign it with
your own key.

## Made from TubeHaus

Youmium is a changed version of [TubeHaus](https://github.com/biolend83/tubehaus) (branch `android-app`, 3.1.0) by
biolend83 and contributors, who made the video player, the engine and most of the app. Changed since 30 December 2026 by
nikeshsundar: the phone design, name, icon and app id; Auto speed, On the go, picture-in-picture for Shorts and .zip
import are added step by step; the Music pages are taken out of the menus. TubeHaus's makers have nothing to do with this version, so
please don't report its problems to them.

## Licence

[GPL-3.0](LICENSE), the same as TubeHaus. The Archivo and Pretendard fonts are under the SIL Open Font License 1.1
(`common/fonts`). The notices of the bundled scripts are in `common/sabr`.

Not affiliated with, endorsed by or sponsored by YouTube or Google. "YouTube" is a trademark of Google LLC. It comes with
no warranty.
