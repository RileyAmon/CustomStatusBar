# Custom Status Bar (Galaxy Z Flip 5)

iOS-style status bar overlay: clock, dual-SIM bars (data SIM = bars on top, other SIM = dots below),
3G/LTE/5G label, Wi-Fi only when connected, 4 battery styles, charging animations, auto light/dark icons.

## Build with GitHub (no PC needed)
1. Create a repo, upload everything in this folder (keep the `.github` folder).
2. Open the **Actions** tab > **Build APK** > **Run workflow** (it also runs on every push).
3. When it finishes, open the run and download the **CustomStatusBar-apk** artifact, unzip, install `app-debug.apk`.

## Setup on phone
1. Open the app > **Enable accessibility service** > Custom Status Bar > On.
   If it's greyed out: Settings > Apps > Custom Status Bar > ⋮ > **Allow restricted settings**, then retry.
2. Tap **Allow phone permission** (needed for the SIM bars and 3G/LTE label).
3. Hide the stock icons with Good Lock > QuickStar so they don't show under the overlay.

## Not included yet
Notification icons, Samsung mode names, hiding in fullscreen apps, cover screen. Shows in landscape by default (optional toggle to hide).

## Dynamic island
Enable **notification access** in the app (step 3). Same "Allow restricted settings" trick applies if it's greyed out.
- New notifications expand the island (tap = open, swipe up = dismiss). Live activities (call, navigation, timer/stopwatch,
  ride apps like Bolt, music, progress/downloads) sit in the compact island; long-press it to expand.
- Status bar items fade out automatically when the island overlaps them.
- Glass = frosted look built from a screenshot of what's behind the island (refreshed while it's idle).
- On the lock screen, message content is hidden (app name only).

### Island interactions
- Hold an expanded banner = open its app. Tap = keep it open. Swipe up = dismiss.
- Messages show a **Reply…** bar (opens a small typing popup). Music shows prev / play-pause / next.
  Calls, downloads and ride/nav apps show their own action buttons (End, Cancel…).
- Two live activities: the second one appears as a small bubble next to the pill.
- System banners: charging / fully charged, low battery (20% and 10%), Bluetooth connected, Wi-Fi connected.
  Step 4 in the app grants the permissions needed to show device and network names.
