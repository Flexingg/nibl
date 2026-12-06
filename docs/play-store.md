# Salt on Google Play: console runbook

Everything to paste into Play Console for **Salt** (Nibl's Google Play build) (`com.cor925.salt`, the `play` flavor), under the same Cor925
developer account as Word. Listing text lives in `fastlane/metadata/android/en-US/`. Modeled on Word's
`docs/play-store.md`; the differences are health data, Health Connect and the Wear OS app.

The play build has no Sparky server. Everything is kept on the phone (Room) and mirrored to Firestore under the
Cor925 account when signed in (`docs/cor925.md`). Food search uses Open Food Facts and USDA FoodData Central.
The AI features (photo logging, label scanning, the assistant) use the provider and API key the user enters.

**USDA key:** set the `USDA_API_KEY` repository secret, which the release workflow passes to the Play bundle
build, or `usdaApiKey` in `~/.gradle/gradle.properties` for a local build. Get a key at https://fdc.nal.usda.gov/api-key-signup.
Never commit it. Without one the build uses USDA's shared, rate-limited `DEMO_KEY`.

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

**Health apps declaration** (Policy > App content > Health apps): tick **Nutrition and weight management**.
Not a medical device.

**Health Connect** (Policy > App content > Health Connect permissions): the play build asks for **nutrition,
hydration, weight and body fat** only, read and write. Every other read permission, plus
`READ_HEALTH_DATA_IN_BACKGROUND` and `READ_HEALTH_DATA_HISTORY`, is removed from the play manifest
(`tools:node="remove"`, `app/src/play/AndroidManifest.xml`). The Sparky build keeps them. Justifications:

| Permission | Justification |
|---|---|
| `WRITE_NUTRITION` | Food the user logs in Salt's diary is written to Health Connect so other health apps see their intake. |
| `READ_NUTRITION` | Reads Salt's own records back so a meal is never written twice, and shows meals other apps logged in the diary. |
| `WRITE_HYDRATION` | Water the user logs in Salt is written to Health Connect. |
| `READ_HYDRATION` | Shows water logged by other apps in today's water total, without counting Salt's own records twice. |
| `WRITE_WEIGHT` | Weigh-ins logged in Salt are written to Health Connect. |
| `READ_WEIGHT` | Imports weigh-ins from scales and other apps into the weight trend, which drives the adaptive calorie target. |
| `WRITE_BODY_FAT` | Body fat logged with a weigh-in is written to Health Connect. |
| `READ_BODY_FAT` | Shows body fat from smart scales with the weight trend. |

Salt reads only while it is open, and only from the time the user connects.
The privacy policy must describe Health Connect data use. Play checks the policy text.

**Foreground service:** `shortService` (launcher commands). If Play Console asks for the foreground service
declaration, describe it as "answers a user's launcher command, such as finding a food, for under a minute".

**Data safety:**

| Question | Answer |
|---|---|
| Collects or shares user data? | **Yes** |
| Encrypted in transit? | **Yes** |
| Deletion? | **Yes**: Settings > Cor925 account > Delete account, and https://cor925.com/delete-account |
| Account creation | **OAuth (Sign in with Google)** |

Collected, purpose **App functionality** + **Account management**:

| Category | Type | Collected | Shared | Notes |
|---|---|---|---|---|
| Personal info | Name, Email address | Yes (optional) | No | Google sign-in for the Cor925 account; the email is how family members find a shared diary |
| Health and fitness | Health info | Yes (optional) | No | Weight, body fat (synced to the account when signed in) |
| App activity | Other user-generated content | Yes (optional) | Yes* | Food diary, foods, recipes, meal plans, water, fasts (synced when signed in) |
| Photos | Photos | No | Yes* | Entry and progress photos stay on the phone; a photo the user asks the AI about goes to their AI provider |
| Camera frames | - | No | No | Barcode scanning runs on device (ML Kit) |

\*Shared only at the user's request:
- **AI assistant, photo logging, label scanning.** The question, the photo, and the diary data the assistant looks
  up go to the AI provider the user picked (OpenAI, Anthropic, Google, ...), with the user's own API key. The app
  says so where the assistant starts.
- **Family sharing.** The diary is visible to people the user adds by email. It can be stopped at any time.

User-initiated transfers like these may be left out of "shared" under Play's rules. Declaring them is the
conservative choice.

Food search sends the search text or barcode to Open Food Facts and USDA, with no user identifiers. That is not
collection.

## 4. Testing

Same as Word, and the same tester group can be reused:
1. **Internal testing**: upload the AAB, confirm Play-signed Google sign-in once the App signing fingerprints
   are in Firebase.
2. **Closed testing**: at least 12 testers opted in for 14 days in a row (personal developer account).
3. **Apply for production** after 14 days.

## 5. Before production

- [x] Diary on Firestore, no Sparky server in the play build
- [x] Android app `com.cor925.salt` registered in Firebase, `FirebaseConfig.APP_ID` set
- [ ] Fingerprints added in Firebase: upload key, debug key, Play App Signing key
- [ ] Firestore rules and index for `users/{uid}/apps/salt` deployed from the `cor925` repo (`npm run deploy:rules`)
- [ ] cor925.com privacy policy covers Salt, Health Connect, family sharing and the BYOK AI; delete-account page
      deployed (it removes Salt data)
- [x] Unused Health Connect permissions removed, no background or history read
- [ ] `usdaApiKey` set for the release build
- [ ] Icon, feature graphic, phone and Wear screenshots
- [ ] Health apps, Health Connect, Data safety, content rating, target audience, ads, app access all done
- [ ] 12+ testers x 14 days
