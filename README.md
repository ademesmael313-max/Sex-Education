# Sex Education — Telegram Channel Tracker (Android)

A native Android app that **tracks the [t.me/Sex_educationo](https://t.me/Sex_educationo) Telegram channel**, with an Instagram-style interface:

- 🧭 **Bottom navigation bar** — Home / Search / Saved tabs with a sliding pill indicator
- ❤️ **Like, share, save** — an action row on every post; **double-tap any photo to like it** with a big heart burst animation (personal likes stored on your device)
- 🖼️ **Full-bleed photos** — edge-to-edge media in large cards, just like a photo feed
- 🎨 **New gradient logo** (violet → pink → orange) on the launcher, splash and header
- 🌊 **High-craft motion** — directional screen pushes (the previous screen recedes in 3D depth), rubber-band overscroll that stretches the gaps between cards, filters that glide cards to their new spots, a liquid heart fill that sloshes as you like, and odometer-style rolling view counts
- 📖 **Post detail with container transform** — tapping a card expands it seamlessly into a calm fullscreen reading surface (Material Container Transform: bounds, corner radius and color morph as one continuous surface); back reverses the morph toward the card
- 🌀 **Tiered navigation motion** — hierarchical sub-screens (Settings) step in with a Shared-Axis Z-depth rise (no side sweeps), tabs crossfade subtly both ways, and every tier degrades to a plain crossfade when animations are disabled
- 🏔️ **Collapsing editorial header** — the detail hero retreats with parallax depth and a gentle scale-down as you scroll, handing its identity to a translucent pinned top bar (title, back/share/save with scrim pills); all render-thread properties, so scrolling stays at full frame rate
- 🎯 **Unified motion system** — one set of calm motion tokens (short/medium/long durations, no-bounce spring presets) drives every animation in the app, with live reduced-motion awareness: toggling system animation settings applies instantly, no restart
- 🔍 **Morphing search & instant filtering** — a calm search pill above the filter chips expands in place into a search surface (recent + suggested safe queries); typing debounces and filters the feed live, combined with the active category chip — matching cards glide into place via DiffUtil, with a supportive empty state (Clear search & filters, suggested topics)
- 🎨 **Adaptive topic tinting & reading comfort** — feed cards and the reading surface carry an ultra-subtle color wash keyed to each post's topic (sage/slate/terracotta/lavender, AA contrast preserved); the `Aa` button opens reading comfort: text-size slider with haptic ticks, line-spacing presets, Auto / Sepia / Calm-dark reading themes with live preview — persisted and applied to the article instantly
- 🔒 **Privacy-first safety** — Recents switcher shows a blank card by default (FLAG_SECURE, toggleable), a quick-exit eye-off button instantly covers the app with a neutral notes screen (long-press to return, state preserved), and the PIN/fingerprint lock keeps guarding after backgrounding
- 🌊 **Capped staggered entrance & haptics** — the feed settles in as a calm capped wave on first load (reduced-motion fades only), and interactions carry semantic haptics: selection detents on chips/tabs, soft confirmations on likes/bookmarks/quiz answers, gentle corrections, completion pulses
- 🌱 **Gentle check-ins & resume reading** — articles end with a zero-pressure "How did this land?" row (Clear / Revisit later / Glossary check — toggle off by tapping again); the home screen pins a quiet Continue-reading card (eyebrow, title, tint pill, animated progress bar, session dismiss, neutral under privacy mode) that jumps back mid-lesson; a Revisit-later feed filter collects flagged lessons (no scores, no streaks, throttled disk writes)
- 🧭 **Floating TOC scrubber** — long articles grow a calm corner pill with a reading-progress ring and current-section label ("2 / 6 · Consent"); tapping it expands a chapter jump-list (active section tinted + bold, 48dp rows) that glides to the tapped heading below the top bar; it nudges above the read-aloud player, hides on short articles, and collapses on back/scrim tap
- 🌿 **"What happens next?" scenarios** — a branching-path icon opens private decision practice: 2–3-step paths (late-night photo request, consent moments, group-chat pile-ons, the protection talk) with calm directional step transitions, an outcome reflection + key-takeaway pill + copyable sample phrasing, and effortless rewind to explore another path (nothing is scored)
- ⚖ **Contraception explorer** — a comparison icon opens a judgment-free method guide: filter chips (category, hormone-free, STI protection), animated typical-vs-perfect-use effectiveness bars with exact percentages, duration/reversibility/STI badges per card, and a side-by-side Compare(2) sheet weighing trade-offs with clinician questions (educational footer included)
- 🗺 **Layered diagrams** — articles on cycles, contraception and pregnancy embed a calm schematic diagram (ring / step bands / timeline): layer chips cross-fade one concept on at a time (cycle phases, barrier steps, trimesters — multi-layer compare on the cycle), and soft annotation dots expand a note card below; normalized pins stay aligned across screen sizes, with rotation-stable selection and reduced-motion fallbacks
- 🛡 **Crash-free article opening (v1.31–v1.32 stability fixes)** — two Android-13 crashes in the card→article flow are fixed: photos now decode in a form the navigation snapshot can always draw (with the shared-element capture degrading gracefully if an undrawable image ever appears), and the expand morph itself falls back to a plain appearance instead of crashing when the window transition machinery hands it a detached/ghost view (a framework race)
- 🎧 **Private read-aloud mini-player** — a headphones button reads the article with the offline system voice (paragraph queue, skip back/forward, speed presets 0.85×–1.5×); the floating pill (thin progress edge) morphs into a control card and pauses itself on headphone unplug, audio-focus loss or when the app is covered
- 💭 **"Ask Yourself" reflection cards** — a private deck of flippable index cards (speech-bubble toolbar action): realistic scenarios on the front flip into supportive sample phrasing, "why this works" notes and journal cues, with copy-phrase and mark-as-practiced; calm 3D Y-axis flip with reduced-motion crossfade
- 🧩 **Self-check quiz** — a calm quick quiz (toolbar sparkles): multiple-choice with muted sage/teal vs soft-amber feedback and inline explanations, plus a swipeable Myth-vs-Fact deck with tilt physics, spring-back, undo, and Myth/Fact buttons for accessibility
- 📚 **Contextual glossary sheet** — every post detail shows clarification chips for terms it mentions (consent, PrEP, STIs…) plus a Myth-vs-Fact reveal; the organic bottom sheet morphs between terms and animates Myth (amber) ↔ Fact (teal) accents, without ever leaving your reading position
- 📱 Full feed of all channel posts — text with links and emojis, photos, video thumbnails, view counts and dates
- ✍️ **Inter typography** (4 bundled weights) with a tuned type scale for effortless reading
- 🗓 **Date sections** between posts (Today / Yesterday / 12 Mar 2026) so the feed reads like a timeline
- 🏷 **NEW badges** on posts published since you last opened the app
- 🖼️ **Fullscreen photo viewer** with pinch-to-zoom, pan and a shared-element transition that flies the image in from the feed
- 🎬 **In-app video player** — tapping a video post plays it inside the app in a fullscreen dark player (no jump to Telegram)
- 🖼️ **Photo albums** — swipe through all photos of a post in the fullscreen viewer (pinch-to-zoom on every page), and save any photo to your gallery
- 📤 **Share as a card** — the share icon on each post renders a branded image card (channel header, photo, text, date) to send anywhere
- 🔎 **Full-history search** — search across every post of the channel (the history is downloaded once and then searched instantly, offline included)
- 🏷 **AI topic tags & filters** — posts are auto-classified into topics (Puberty, Relationships, Consent, Safety, Contraception, …); filter chips under the header browse the feed by topic (tap a post's tag chip too)
- 👁 **Unread filter** — an Unread chip with a live count shows only posts you haven't opened; NEW badges now persist until you actually open each post; mark everything read with one ✓
- 🔖 **Bookmarks** — save posts for quick offline reading from the bookmarks screen
- ✨ **Animated UI**: splash screen, shimmer skeleton, staggered card cascade, slide-in pages while scrolling history, collapsing channel header with parallax watermark, scroll-to-top button, edge-to-edge layout, dark mode
- ⬇️ Endless scrolling — keeps loading older posts automatically
- 🔔 **New-post notifications** — a background check runs roughly every 15 minutes and notifies you when the channel publishes something new
- 🌐 **Translate button on every post** — one tap translates the post into Amharic (default) or Afaan Oromoo, Tigrinya, Somali or English (pick in Settings or on the language chip). Gemini-powered when an API key is set; otherwise a free translation engine is used. Cached per post and language
- 🔊 **Listen button on every post** — text-to-speech reads the post aloud; if you've opened a translation (e.g. Amharic) it reads that instead, falling back to the default voice when no language voice is installed
- 📴 **Offline reading** — every fetched page (including pages you scroll back through) is saved on your phone; open the app with no internet and your feed loads from the offline cache with an "offline" banner. Photos you've viewed are cached too
- 📉 **Data saver** (Settings) — skips preloading photos so the app uses less mobile data; photos load only when you scroll to them
- 🇪🇹 **Amharic interface** — the whole app UI switches to አማርኛ automatically on phones set to Amharic, or force it manually with the in-app language switcher (Settings → App language: System default / English / አማርኛ)
- 🔒 **Privacy lock** — optional 4-digit PIN with **fingerprint / face unlock** (Settings → App lock). The app re-locks automatically whenever it goes to the background, and screenshots/recents are hidden while the lock is on
- 🕶 **Discreet app icon** — Settings toggle makes the app appear as **"Notes"** with a neutral icon on the home screen
- ✨ **AI Description button on every post** — tap it to generate a short description of the post (shown expanded inside the card, cached forever). Powered by Google Gemini when you add a free API key (Settings → AI descriptions), and by a built-in on-device summarizer otherwise, so it works even offline. Menu → **Generate all descriptions** fills in every loaded post at once
- 🔗 Tap a post to open it in Telegram

The Inter font files in `app/src/main/res/font/` are licensed under the SIL Open Font License (copy in `app/src/main/assets/INTER_OFL.txt`).

No Telegram API token or bot is needed: the app reads the channel's **public web feed** (`https://t.me/s/Sex_educationo`), which is available for every public channel.

## 📲 Get the APK

Every push to this repository is built automatically by [GitHub Actions](.github/workflows/build-apk.yml):

**Download the APK here: https://github.com/ademesmael313-max/Sex-Education/releases/latest/download/Sex-Education.apk**

Or scan this QR code with your phone:

![Download QR code](download-qr.png)

To install on your phone: download the APK, open it, and allow "Install unknown apps" when Android asks. The APK is signed with the key stored in `keystore/release.p12`, so future versions install as updates on top of it.

## 🛠️ Open in Android Studio

The project is a standard Gradle project with the wrapper included — nothing else to configure:

1. Clone the repository (`git clone https://github.com/ademesmael313-max/Sex-Education.git`) or download it as a ZIP
2. In Android Studio: **File → Open…** and select the project folder
3. Let Gradle sync (first sync downloads dependencies — requires internet)
4. Connect a phone with USB debugging (or start an emulator) and press **Run ▶**

Requirements: Android Studio Koala or newer (any recent version), JDK 17 (bundled with Android Studio), Android SDK platform 34 (Android Studio installs it on request).

Command line alternative:

```bash
./gradlew :app:assembleDebug      # debug APK
./gradlew :app:assembleRelease    # signed release APK
```

## ⚙️ Changing the tracked channel

Open `app/src/main/java/com/sexeducation/app/ChannelConfig.kt` and change `CHANNEL_USERNAME`, then push — CI rebuilds the APK automatically.

## Project layout

```
gradlew, gradle/wrapper/     Gradle wrapper (open and build in Android Studio)
app/src/main/java/com/sexeducation/app/
  MainActivity.kt       Feed screen: splash, shimmer, animations, endless scroll
  PhotoActivity.kt      Fullscreen photo viewer (shared-element transition)
  ZoomableImageView.kt  Pinch-to-zoom / pan / double-tap image view
  PostsAdapter.kt       RecyclerView adapter rendering each post
  TelegramParser.kt     Parses the public t.me/s/ HTML into posts
  ChannelRepository.kt  Downloads the feed (Jsoup)
  NewPostWorker.kt      WorkManager job + new-post notification
  Tracker.kt            Remembers the newest post you have seen
  ChannelConfig.kt      Channel username (edit this to track another channel)
```
