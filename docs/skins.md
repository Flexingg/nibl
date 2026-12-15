# Skins

Salt has three skins. A skin is a whole user interface, not a colour swap: each draws its own home screen with
its own layout, gestures, type and theme. All three sit on the same view models, repositories, routes and features,
so switching skins never changes your data. Pick one in **Settings → Skin** (or from the Liquid drawer or the
Expressive **You** tab).

| Skin | Home screen | Look |
|---|---|---|
| **Classic** | The Living Flow diary (unchanged) | Frosted glass, tomato accent |
| **Expressive** | Tabs: Today, Plan, Kitchen, You. Floating toolbar + FAB, shape-morphing calorie hero with a wavy ring, wavy macro bars, connected button groups, segmented meal lists that swipe away | Material 3 Expressive: tonal violet (or your wallpaper's colours), big shapes, emphasized type, springy motion |
| **Liquid** | Calories and protein as two vessels of layered liquid (one band per food). Hold a vessel to peek inside; keep holding (under a second) to lock it open, then swipe a food away or tap it for nutrition facts. A docked search pill logs in one tap. Carbs and fat as tubes. Swipe the hydration tank a bottle at a time. Everything else is in a pull-up drawer | Lavender paper, terracotta, royal violet and teal; Fraunces, Plus Jakarta Sans and JetBrains Mono |

## Theme colour

**Settings → Appearance → Theme colour** recolours every skin (and the home screen widgets) from one choice:

- **Device**: your wallpaper's colours (Android 12+).
- **Built-in**: each skin's own colours (Classic tomato, Expressive violet, Liquid lavender).
- **Custom**: a swatch, or any colour from the hue and vividness sliders.

A picked colour becomes a full tonal scheme (`ui/theme/SeedScheme.kt`): tones are worked in CIE LCh, whose lightness
is Material's "tone", so tone-40 primaries and tone-90 containers keep their on-colours readable whatever the colour.
Classic keeps its neutral Living Flow surfaces with the new accent; Expressive takes the whole scheme; Liquid grows
its paper, chips and protein vessel from the colour while calories stay warm and water stays teal
(`liquidPaletteFor`). The choice is stored as `theme_seed_color` (absent unless Custom) next to `device_colors`.

## The kitchen in every skin

A dish put on the **Family Table** stays there for 12 hours; then its leftovers move to the **fridge** for 10 days,
or until someone marks them gone (`FamilyTableDish.stage()`). Every skin shows what's on the table, in the fridge and
in meal prep as a strip (`ui/kitchen/KitchenShelf.kt`): tap to log a serving to the meal for now, hold for ½, 1½ or
2 servings, the recipe, or "Not in the fridge anymore" (with undo). Classic shows it under the header, Expressive at
the top of Today and on the Kitchen tab, Liquid as chips under the search pill. The Kitchen page lists the table and
the fridge separately.

## Expressive has everything Classic has

Expressive's **Today** tab follows the same home tiles as the Classic diary (change them with **Arrange Today** at the
bottom of the tab: move a card up or down, hide it, bring it back). Each tile is drawn the Expressive way: the
calorie hero with the weekly calorie bank under it, water, weight, the weekly review, fasting and caffeine, leftovers,
family, planned food, the meal plan, shopping, what fits, a "log a whole meal" card (yesterday's or your usual,
templates), the weight-vs-calories trend, and cards for reports, progress photos and Health Connect. Hold a tile for
its quick actions (the same list as Classic, `ui/screens/HomeTileHoldActions.kt`).

The meals have Classic's actions too:

- **Meal menu** (tap the header or ⋮): copy yesterday's meal, templates, select its foods, copy or move the meal,
  save it as a template, put it on the Family Table, share it with family, clear it.
- **Add button**: tap to search, hold to scan a barcode.
- **Food**: tap to edit, swipe to remove, hold for a menu: select, add a serving, duplicate, move, copy, edit the
  food, put it on the Family Table, remove.
- **Selecting**: with foods picked, the floating toolbar turns into move, copy, Family Table and delete.

**By meal | Timeline** above the meals switches both skins between the meal lists and a timeline of the day in the
order it was eaten (`ui/diary/FoodTimeline.kt`; Classic `ui/screens/DiaryTimeline.kt`, Expressive
`timelineSection`). Foods logged at the same minute share a time; gaps of an hour or more are shown; foods with no
time set wait at the end. The choice is stored as `diary_view` and shared by both skins.

Also on Today: swipe sideways to change day, the "fasting since your last meal" chip, the update banner, the
kitchen-closed card with Reopen, sync messages, and the widget's "share this meal" request. The sheets and dialogs
are Classic's own (`DiaryOverlays`), so editing, moving, templates, sharing and goal changes work the same in both.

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
