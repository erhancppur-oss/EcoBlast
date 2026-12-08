# Eco-Blast: Terraforming

Tap-to-blast puzzle game for Android (Kotlin, MVVM, SurfaceView/Canvas game loop). Every graphic and
every sound is generated in code: there are no PNG or audio assets.

Package: `com.maximasoft.ecoblast` · minSdk 24 · targetSdk 36 · AGP 9 (built-in Kotlin) · Gradle 9.1

## Build

Open the folder in Android Studio, or:

```
./gradlew assembleDebug          # debug APK (Google's AdMob TEST ids)
./gradlew testDebugUnitTest      # rules + level balance simulation
./gradlew bundleRelease          # signed AAB if keystore.properties exists
```

Release builds use the real AdMob app `ca-app-pub-1210933263813150~7962368920` (banner, interstitial
and rewarded units in `app/build.gradle.kts`); override with `-PADMOB_APP_ID=… -PADMOB_BANNER=…
-PADMOB_INTERSTITIAL=… -PADMOB_REWARDED=…`. Debug builds always use Google's test ids.

## Project structure

```
Eco-blast/
├── build.gradle.kts, settings.gradle.kts, gradle.properties
└── app/
    ├── build.gradle.kts, proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── assets/levels.json                 20 hand-made levels (21–60 are generated)
        │   ├── res/values{,-tr,-es,-de,-fr,-ru}/strings.xml
        │   ├── res/layout/activity_main.xml, activity_game.xml
        │   ├── res/drawable/…                     glossy buttons, panels, vector launcher icon
        │   └── java/com/maximasoft/ecoblast/
        │       ├── EcoBlastApp.kt                 service locator (store, levels, sound, haptics, ads)
        │       ├── ads/AdManager.kt               UMP consent, banner, interstitial (every 2nd transition), rewarded
        │       ├── data/LevelRepository.kt        JSON levels + endless generator
        │       ├── data/ProgressStore.kt          stars, best scores, unlocks, settings
        │       ├── feedback/SoundSynth.kt         WAV synthesizer for all effects
        │       ├── feedback/Feedback.kt           SoundPool player, VibrationEffect haptics
        │       ├── game/model/Model.kt            Kind, Block, Goal, LevelSpec
        │       ├── game/logic/Board.kt            pure rules: groups, power-ups, chains, terrain, magma, gravity
        │       ├── game/engine/GameEngine.kt      animation (spring landing), effects, drawing, phases
        │       ├── game/engine/GameSurfaceView.kt render thread / game loop
        │       ├── game/fx/ParticleSystem.kt      pooled particles (drops, leaves, stars, shards…)
        │       ├── game/fx/Juice.kt               screen shake, floating texts, beams
        │       ├── game/render/BlockArt.kt        procedural glossy blocks and power-ups
        │       ├── game/render/TerrainArt.kt      dry earth / river / forest tiles, trees
        │       └── ui/
        │           ├── common/Ui.kt, Views.kt, CommonDialogs.kt   dialogs, HUD widgets, help, settings, level map
        │           ├── menu/MainActivity.kt (+ MenuViewModel), MenuViews.kt (animated background, logo)
        │           └── game/GameActivity.kt, GameViewModel.kt
        └── test/…/LevelBalanceTest.kt             greedy-bot simulation of all 60 levels
```

## Rules

- Tap 2+ touching blocks of one color.
- Water (blue) waters dry land under and around it; Forest (green) grows trees on watered land;
  Sun (yellow) charges the Eco-Boost bar; Blossom (purple) gives bonus points.
- Magma can't be tapped: a blast next to it cools it to stone, the next one breaks it.
- 5–6 blocks → Wind Turbine (row or column), 7–8 → Nature Bomb (3×3, turns it into forest),
  9+ → Solar Flare (every block of its color). Power-ups set each other off in chains.
- Full Eco-Boost: terraforms 10 cells and cools all magma.
- Goals: grow forest, water land, collect colors, break magma. Leftover moves become turbines at the end.
