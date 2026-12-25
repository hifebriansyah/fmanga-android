# fmanga for Android

The native Android app (named **FM** on the phone) of [fmanga](../fmanga), the manga server on the home network. Plain Java and Android
views, with no libraries and no Gradle. It runs on Android 7.0 (API 24) and later.

## What it does

- Shows your library, what is hot now, and how full the server's disk is.
- Searches the manga sources of the server, and adds titles to or removes them from the library.
- Lists chapters and asks the server to download them.
- Reads chapters page by page, left to right: tap for the next page, with buttons for the previous and next chapter.

## Server address

The app starts with `http://192.168.0.42:3001`, where [fmanga](../fmanga) runs. You can change it in the app; the default is `DEFAULT_URL` in
`ApiClient.java`. The phone must be on the home network, and the connection is plain HTTP.

## Files

All code is in `src/id/febri/fmanga/`.

| File | What it is |
|---|---|
| `ApiClient.java` | Calls to the server, and the default address |
| `MainActivity.java` | Library, hot list and settings |
| `SearchActivity.java` | Search in the sources |
| `MangaActivity.java` | One manga and its chapters |
| `ReaderActivity.java` | The reader |
| `SwipePager.java`, `PullToRefreshLayout.java` | Shared screen parts |

## Build

```bash
./build_apk.sh
```

It makes `fmanga.apk`. The script expects this project in `/var/www/f-manga-native` and the Android SDK in `/opt/android-sdk` (platform 34,
build tools 34.0.0), so change `PROJ` and `SDK` at the top to build elsewhere. The signing key is a debug key in `~/.android/`
(`sumidoku-debug.keystore`, from the app's old name), made on the first build. Keep it: Android refuses an update signed with another key.
APK files are not in git.
