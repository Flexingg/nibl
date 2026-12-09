# Skins

Salt has three skins. A skin is a whole user interface, not a colour swap: each draws its own home screen with
its own layout, gestures, type and theme. All three sit on the same view models, repositories, routes and features,
so switching skins never changes your data. Pick one in **Settings → Skin** (or from the Liquid drawer or the
Expressive **You** tab).

| Skin | Home screen | Look |
|---|---|---|
| **Classic** | The Living Flow diary (unchanged) | Frosted glass, tomato accent |
| **Expressive** | Tabs: Today, Plan, Kitchen, You. Floating toolbar + FAB, shape-morphing calorie hero with a wavy ring, wavy macro bars, connected button groups, segmented meal lists that swipe away | Material 3 Expressive: tonal violet (or your wallpaper's colours), big shapes, emphasized type, springy motion |
| **Liquid** | Calories and protein as two vessels of layered liquid (one band per food). Hold a vessel to peek inside; hold two seconds to lock it open, then swipe a food away or tap it for nutrition facts. A docked search pill logs in one tap. Carbs and fat as tubes. Swipe the hydration tank a bottle at a time. Everything else is in a pull-up drawer | Lavender paper, terracotta, royal violet and teal; Fraunces, Plus Jakarta Sans and JetBrains Mono |

## How it fits together

```
MainActivity
 └─ ByteLogTheme                       (Classic theme, always underneath)
     └─ SkinTheme(skin)                (ui/skin/SkinTheme.kt: colours, type, shapes for Expressive / Liquid)
         └─ NavHost
             ├─ "diary"  → DiaryScreen | ExpressiveHomeScreen | LiquidHomeScreen   (picked by LocalAppSkin)
             └─ every other route: the shared page, wearing the skin's theme
```

- `ui/skin/AppSkin.kt`: the `AppSkin` enum and `LocalAppSkin`. The choice is stored as `app_skin` in
  `SettingsRepository.appSkin`.
- `ui/skin/HomeActions.kt`: every place a home screen can go, built once in `MainActivity.homeActions()` from the
  same routes the Classic diary uses, plus `features()`, the single list of features each skin lays out its own way
  (Expressive's tabs, Liquid's drawer). A new feature added there appears in both skins.
- `ui/skin/SkinCommon.kt`: undo snackbars (including food logged from the search page), and the sheets every skin
  opens the same way (edit an entry, water, weight).
- `DiaryViewModel.searchFoods()` and `logFood()`: on-device search and one-tap logging, used by the Liquid pill.
- Shared pages under a non-Classic skin: `SkinTheme` sets `LocalSkinBackground` (which `fluidBackdrop()` paints
  instead of the Living Flow blooms), solid tonal `LocalFluid` colours, and the skin's macro colours.

## Adding a skin

1. Add an entry to `AppSkin`.
2. Give it a colour scheme, typography and shapes in `SkinTheme`.
3. Write its home screen taking `DiaryViewModel` and `HomeActions`, and lay out `actions.features(...)` so every
   feature is reachable.
4. Add it to the `when` in `MainActivity`'s `"diary"` page and a preview in `SkinPickerCard`.
5. Add it to `SkinScreensRenderTest`.

## Fonts

The Liquid skin bundles static, subsetted cuts (Latin) of three SIL Open Font License fonts in `app/src/main/res/font`
(about 230 KB together): Fraunces Bold and Black, Plus Jakarta Sans Medium, SemiBold and ExtraBold, and JetBrains
Mono Bold. Their licences are in `docs/fonts/`.
