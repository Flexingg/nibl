# Salt

A fast food and macro tracker for Android and Wear OS. Everything you log stays on your phone.

Salt was called Nibl, and before that ByteLog. It used to be a client for a Sparky Fitness server; it no longer needs
one, and has no server of its own.

## Two builds

| Build | Application id | What it is |
|---|---|---|
| **Open source** (`foss` flavor) | `com.bytelog.app` | No account. Sideloaded from [GitHub releases](../../releases) and keeps itself up to date. Installs of Nibl update to it in place. Reads activity, sleep and history from Health Connect, and can import your Health Connect food history. |
| **Google Play** (`play` flavor) | `com.cor925.salt` | The same app with an optional Cor925 account that backs your diary up to the cloud and shares it with family. |

The Wear OS app (`wear` module) has the same two flavors and ids; a watch app only pairs with the phone app of the
same build.

## Features

- Logging: search what you've logged before first, then your foods, then USDA FoodData Central and Open Food Facts;
  barcode scanning (with the camera or from a saved picture), nutrition-label scanning, meal photos, a multi-add
  tray, saved meals and recipes.
- The diary: by meal, or as a **Timeline** of the day in the order you ate (switch with "By meal | Timeline" above
  the meals; the choice is kept). The timeline shows each time with its foods, the gaps between them, and foods
  with no time set (a copied meal, say) at the end, where a tap sets when you ate them.
- The assistant: chat with your own AI model (Claude, Gemini, OpenAI, DeepSeek… with your own key, set in
  Settings > Research assistant). It can read and change your diary and foods, asking before each change, and can
  search the web.
- Planning: plan days ahead, a shopping list priced from your receipts and meal prep batches.
- Health Connect: writes your food and water; reads weight, body fat, steps, sleep and more. In the open source
  build, **Import food history** (Settings > Health Connect) brings in the food other apps logged there: each record
  becomes a diary entry on the day and meal it was eaten, and each named food is saved to My Foods with its calories
  and macros. Food this app wrote, and food already in your diary that day, isn't added again.
- Skins: three complete interfaces over the same app (Settings > Skin). **Classic** (the Living Flow diary),
  **Expressive** (Material 3 Expressive: tabs, a floating toolbar, morphing shapes) and **Liquid** (calories and
  protein as vessels that fill as you eat; hold to look inside). See [docs/skins.md](docs/skins.md).
- Widgets, Quick Settings tiles, launcher commands (`salt://ask?q=…`, `salt://food?q=…`; older `nibl://` links still
  work), and a Wear OS app with a tile and complication.

## Building

```
./gradlew :app:assembleFossDebug          # open source build
./gradlew :app:assemblePlayDebug          # Google Play build
./gradlew :wear:assembleFossDebug
./gradlew testFossDebugUnitTest testPlayDebugUnitTest
```

Release signing reads the `NIBL_*` environment variables (or `keystore.properties`), never committed keys. A USDA
FoodData Central key can be given as `USDA_API_KEY`; without one the shared, rate-limited `DEMO_KEY` is used.

More: [docs/cor925.md](docs/cor925.md) (the Google Play build's account and sync), [docs/play-store.md](docs/play-store.md).
