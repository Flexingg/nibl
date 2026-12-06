# Salt on Google Play: console runbook

Everything to paste into Play Console for **Salt** (Nibl's Google Play build) (`com.cor925.salt`, the `play` flavor), under the same Cor925
developer account as Word. Listing text lives in `fastlane/metadata/android/en-US/`. Modeled on Word's
`docs/play-store.md`; the differences are health data, Health Connect and the Wear OS app.

> **Not ready for production yet.** The play build signs in to the Cor925 account, but its diary still syncs
> through a Sparky server (phase 2 moves it to Firestore, see `docs/cor925.md`). Internal testing is fine now.
> Closed testing should start once phase 2 lands, so testers never see the Sparky server settings.

## 0. Builds

| What | How |
|---|---|
| App bundle (.aab) | `./gradlew :app:bundlePlayRelease` -> `app/build/outputs/bundle/playRelease/app-play-release.aab` (CI attaches it to releases) |
| Wear OS bundle | `./gradlew :wear:bundlePlayRelease`. Upload it to the same app, on the **Wear OS** form factor track |
| Signing | Upload key = the Nibl release key (`NIBL_KEYSTORE_*` secrets / `keystore.properties`). Enroll in **Play App Signing** |
| Version code | `versionCode` in `app/build.gradle.kts` (and `wear/`). Must go up with every upload |

After the first upload, copy **Setup > App signing > App signing key certificate** SHA-1 and SHA-256 into Firebase
(project `cor-1-9-25` > Android app `com.cor925.salt` > Add fingerprint), or Google sign-in fails for installs
from Play.

## 1. Create app

- App name: **Salt: Food & Macro Tracker**
- Default language: English (United States)
- App · Free
- Declarations: Developer Program Policies, US export laws

## 2. Store listing

| Field | Value |
|---|---|
| App name | `title.txt` |
| Short description | `short_description.txt` |
| Full description | `full_description.txt` |
| App icon | `fastlane/metadata/android/en-US/images/icon.png` (512x512, the Salt logo) |
| Feature graphic | 1024x500 (to make) |
| Phone screenshots | 2-8: diary, multi-add search tray, barcode scanner, recipe, water, weight trend |
| Wear OS screenshots | at least 1, round, from the watch app |
| Category | **Health & Fitness** |
| Email | support@cor925.com |
| Website | https://cor925.com |
| Privacy policy | https://cor925.com/privacy (needs a Salt section first) |

## 3. App content

**Ads:** No.

**App access:** "All or some functionality is restricted" -> *"Sign-in is optional. The food diary, search,
barcode scanning, water and weight work without an account. To test the account, tap Settings > Cor925 account >
Sign in with Google and use any Google account."*

**Content rating** (IARC): category **Utility, Productivity, Communication, or Other** (or Reference). No to
violence, sexuality, language, controlled substances, gambling, user interaction, location sharing, purchases.
Expected: **Everyone**.

**Target audience:** **18+** recommended (calorie and weight tracking for minors draws extra review); at most
16-17 and 18+. Not "appeals to children".

**Health apps declaration** (Policy > App content > Health apps): tick **Nutrition and weight management**
(and **Activity and fitness** for the steps/energy shown from Health Connect). Not a medical device.

**Health Connect** (Policy > App content > Health Connect permissions): one justification per permission in the
manifest. Nibl writes nutrition, hydration, weight and body fat (the diary) and reads them back to avoid counting
twice; it reads steps, active/total energy, distance, exercise, sleep, heart rate, resting heart rate, HRV,
SpO2 and blood glucose to show them next to the diary and adjust the energy target.
- `READ_HEALTH_DATA_IN_BACKGROUND` and `READ_HEALTH_DATA_HISTORY` need the strongest case. Nibl only reads while
  it is open (`inForeground`), so **consider removing `READ_HEALTH_DATA_IN_BACKGROUND` from the play build**
  rather than defending it. History is used for trends and the adaptive TDEE.
- Every read permission must be used by a visible feature, or review rejects it. Drop any that aren't (blood
  glucose and SpO2 are the likely ones) before submitting.
- The privacy policy must describe Health Connect data use (Play checks the policy text).

**Foreground service:** `shortService` (launcher commands). If Play Console asks for the foreground service
declaration, describe it as "answers a user's launcher command, such as finding a food, for under a minute".

**Data safety:**

| Question | Answer |
|---|---|
| Collects or shares user data? | **Yes** |
| Encrypted in transit? | **Yes** |
| Deletion? | **Yes**: Settings > Cor925 account > Delete account, and https://cor925.com/delete-account |
| Account creation | **OAuth (Sign in with Google)** |

Collected, **not shared**, purpose **App functionality** + **Account management**:

| Category | Type | Notes |
|---|---|---|
| Personal info | Name, Email address | Google sign-in, optional |
| Health and fitness | **Health info** | Weight, body fat; Health Connect readings shown in the app |
| Health and fitness | **Fitness info** | Steps, energy, exercise from Health Connect |
| App activity | **Other user-generated content** | Food diary, foods, recipes, meal plans, water |
| Photos | Photos | Only if progress photos or food photos are synced; on-device otherwise (then not collected) |
| Camera frames | - | Barcode and label scanning run on device (ML Kit); not collected |

**AI assistant:** the research assistant sends the user's question (and a photo when asked) to the AI provider
the user picks, with the user's own API key. Play counts that as user-initiated transfer to a third party:
declare it as **Shared** (Other user-generated content, Photos) with purpose App functionality, or keep the
assistant out of the play build until it is decided.

## 4. Testing

Same as Word, and the same tester group can be reused:
1. **Internal testing**: upload the AAB, confirm Play-signed Google sign-in once the App signing fingerprints
   are in Firebase.
2. **Closed testing**: at least 12 testers opted in for 14 days in a row (personal developer account).
3. **Apply for production** after 14 days.

## 5. Before production

- [ ] Phase 2: diary on Firestore, Sparky settings hidden in the play build
- [ ] Android app `com.cor925.salt` registered in Firebase, `FirebaseConfig.APP_ID` set, all fingerprints added
- [ ] Firestore rules for `users/{uid}/apps/salt` deployed from the `cor925` repo
- [ ] cor925.com privacy policy covers Nibl and Health Connect; delete-account removes Salt data
- [ ] Unused Health Connect permissions removed; background read removed or justified
- [ ] Icon, feature graphic, phone and Wear screenshots
- [ ] Health apps, Health Connect, Data safety, content rating, target audience, ads, app access all done
- [ ] 12+ testers x 14 days
