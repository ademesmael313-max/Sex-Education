# Sex Education — Telegram Channel Tracker (Android)

A small, native Android app that **tracks the [t.me/Sex_educationo](https://t.me/Sex_educationo) Telegram channel**:

- 📱 Full feed of all channel posts (text with links and emojis, photos, video thumbnails, view counts, dates)
- ⬇️ Endless scrolling — keeps loading older posts automatically
- 🔔 **New-post notifications** — a background check runs roughly every 15 minutes and notifies you when the channel publishes something new
- 🌙 Material 3 design with automatic dark mode
- 🔗 Tap a post to open it in Telegram

No Telegram API token or bot is needed: the app reads the channel's **public web feed** (`https://t.me/s/Sex_educationo`), which is available for every public channel.

## 📲 Get the APK

Every push to this repository is built automatically by [GitHub Actions](.github/workflows/build-apk.yml):

**Download the APK here: https://github.com/ademesmael313-max/Sex-Education/releases/latest**

To install on your phone: download `Sex-Education-v1.0.apk`, open it, and allow "Install unknown apps" when Android asks (Settings → Apps → Special app access → Install unknown apps, depending on your Android version). The APK is signed with the key stored in `keystore/release.p12`, so future versions install as updates on top of it.

## ⚙️ Changing the tracked channel

Open `app/src/main/java/com/sexeducation/app/ChannelConfig.kt` and change `CHANNEL_USERNAME`, then push — CI rebuilds the APK automatically.

## 🛠️ Building locally

Requirements: JDK 17, Android SDK (platform 34), Gradle 8.9+.

```bash
gradle :app:assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

## Project layout

```
app/src/main/java/com/sexeducation/app/
  MainActivity.kt       Feed screen, pull-to-refresh, endless scroll
  PostsAdapter.kt       RecyclerView adapter rendering each post
  TelegramParser.kt     Parses the public t.me/s/ HTML into posts
  ChannelRepository.kt  Downloads the feed (Jsoup)
  NewPostWorker.kt      WorkManager job + new-post notification
  Tracker.kt            Remembers the newest post you have seen
  ChannelConfig.kt      Channel username (edit this to track another channel)
```
