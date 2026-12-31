# Color Tap

A simple Android color-ink reaction game. Tap the color of the word's ink, not the word itself.

## Build

The GitHub Actions workflow builds a debug APK on every push to `main` and when manually dispatched.

1. Open the **Actions** tab.
2. Select **Build Color Tap APK**.
3. Download the **ColorTap-APK** artifact from a successful run.

## AdMob

The project currently uses Google's official test application and ad-unit IDs. Replace them with your own AdMob IDs before publishing. Never publish an app using test ad IDs.

## Game

- 30-second rounds
- +10 points for a correct ink-color tap
- −3 seconds for a wrong answer
- Rewarded ad grants 10 extra seconds
- Interstitial ad is requested after every second completed game
