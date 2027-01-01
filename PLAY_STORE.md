# Google Play release checklist

This checklist is for the current Waybell Java app in this repository. It covers preparing a Play Console release; it does not create or upload a release artifact.

## Project facts to carry into Play Console

- App name/label: **Waybell**. Application ID: `com.waybell.app` (treat this as permanent after publishing).
- Current Gradle values: `minSdk 26`, `compileSdk 36`, `targetSdk 36`, `versionCode 3`, `versionName 1.2`; Android Gradle Plugin 8.13.2; Java 17.
- This project now targets API 36. As of this checklist's date (2026-12-31), new apps and updates must target Android 16 / API 36. Test the Android 16 behavior changes before publishing. Check the linked policy again when submitting because deadlines can change.
- The manifest requests coarse and fine location, notifications, foreground service plus location/media-playback FGS types, wake lock and vibration. It does not declare `ACCESS_BACKGROUND_LOCATION`, camera, microphone, contacts, phone, SMS, or storage permissions. GPS is marked required, excluding devices without GPS.
- The app starts a location foreground service after the user taps **Set destination alarm**, tracks an active trip while Waybell is not visible, and then changes to media playback when ringing. It uses location only for the destination alarm. There is no app account, ads, analytics SDK, embedded map, or app server in the inspected source. Place search uses Android `Geocoder`, which may use a platform geocoding backend; do not claim that no information leaves the device without verifying the behavior and explaining it in the privacy policy/Data safety response.
- Local user-selected audio is opened through Android's document picker. The app stores the active trip in private app storage and clears it when stopped/dismissed.

## 1. Preflight and release build

1. If needed, [register for Play Console](https://support.google.com/googleplay/android-developer/answer/6112435), choose the appropriate personal or organization account, pay the one-time US$25 registration fee and complete identity and any device verification. Confirm the Play developer account is verified and the app will be published under the intended account. For a new personal account created after Nov 13, 2023, Play currently requires a qualifying closed test before production access: at least 12 testers opted in continuously for 14 days. Follow the current account-specific Console instructions.
2. Verify `compileSdk` and `targetSdk` are API 36 (and ensure the matching SDK/build tools are installed). Review Android 16 behavior changes, especially edge-to-edge/system bars, foreground service rules, permission prompts, and location behavior. Discard older API 35 builds.
3. Before release, review the merged manifest and dependencies. Keep only permissions needed for the feature. Confirm the foreground service has the declared `location|mediaPlayback` types and that `FOREGROUND_SERVICE_LOCATION` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK` remain present. This source currently does not request background location; don't add it as a shortcut for a user-started foreground trip.
4. Run the repository's documented checks (`testDebugUnitTest`, `lintDebug`) and exercise the release build on physical devices, including Android 8, Android 13, Android 14+, Android 16, precise-location denied, notifications denied, GPS disabled/lost, app backgrounded/locked, trip cancellation, inside-radius start, and alarm dismissal. Test a cold GPS fix and user-selected audio. Explain in listing/help that alerts depend on location availability and battery/device restrictions.
5. Version 1.2 uses code 3. Check that it has not been used on any track. Every later upload needs a strictly higher version code. Confirm `applicationId` remains `com.waybell.app`.
6. Create a durable upload key in a secure password manager/secret store, outside source control. Keep encrypted backups and do not put passwords or keystore files in the repository. In Android Studio choose **Build > Generate Signed Bundle / APK > Android App Bundle**, create/select the upload key, and build the **release** variant. Alternatively configure Gradle signing with secrets supplied outside tracked files and run `bundleRelease`. Play App Signing uses the upload key to verify this AAB and Google signs device APKs with the app signing key. Keep the upload key and credentials safe.
7. Confirm the resulting artifact is `app-release.aab`, signed with the expected upload certificate, and its package/version/target SDK are correct. Retain the AAB, upload certificate fingerprint, source revision, and release notes in the release record. Do not distribute a debug-signed APK.

## 2. Create the app and complete App content

In Play Console, create the app with **Waybell**, default language, app/game and free/paid choice. Once created, the package name is fixed. Complete the Dashboard tasks and App content declarations before review.

- **Privacy policy:** verify [the public page](https://meranamvarun.github.io/geolocation-alarm/) and enter its URL. Check that the privacy email reaches Varun MS. Describe precise/approximate location use during an armed trip, how long trip data is retained, the on-device trip storage, platform geocoder/place search, audio picker, and how users stop/delete an active trip. Provide contact details. Keep the policy consistent with actual networking and SDK behavior.
- **Data safety:** answer from the shipped release and all included SDKs, not just the source's intent. The app has no account or analytics SDK and stores trip state locally, but inspect SDK/merged-manifest behavior and verify whether Geocoder sends the entered place text to a service. Disclose any data collected/shared by the app or its SDKs and complete the data deletion/security questions accurately. If nothing is collected/shared as Play defines those terms, select that only after validating platform-service handling.
- **Ads:** declare no ads if the release has none.
- **App access:** no login or gated account access is apparent; state that reviewers can access all features without credentials. Include concise review instructions: grant precise location, enable device location, set a destination/radius, start a trip, background the app, and approach the destination (or use a controlled test location) to verify the foreground notification and alarm. Explain local audio selection if testing that path.
- **Content rating:** complete the IARC questionnaire based on the actual app (utility, no user-generated content, no ads, no account). Do not guess answers; submit the questionnaire and use the generated rating.
- **Target audience and families:** declare the actual intended audience truthfully. Do not select children unless the app and its design/policy posture meet Families requirements.
- **News, financial, health, government, or other special declarations:** answer based on the app's actual functionality. Waybell appears to be a general travel utility, not one of these categories.
- **Foreground service / permissions declarations:** disclose the location and media playback FGS use when Console prompts. State that the user explicitly starts a destination alarm; location continues only for the active trip while the screen/app can be off; the foreground notification lets the user cancel; location is used to determine distance and ring, then location tracking stops and playback continues until dismissed. Provide an accessible link to a short demonstration video showing consent, start, notification, backgrounded tracking/cancel, and alarm/dismiss. Don't characterize this as passive/background location: there is no `ACCESS_BACKGROUND_LOCATION` permission in the current manifest, but Play may still apply its background-location policy to location collected by an FGS while the app is not visible. Answer the Console's policy questions accurately and follow any resulting review requirements.
- **Precise location:** the manifest requests `ACCESS_FINE_LOCATION` because the app's proximity alarm needs GPS-level distance estimates, along with coarse location. If a precise-location declaration is shown, explain why coarse access cannot provide the intended destination alert accuracy and attach evidence requested by Console. Avoid collecting location outside an armed trip.
- **Foreground service types:** retain and explain both declared types: `location` for active trip tracking and `mediaPlayback` for the ringing alarm. On target API 34+, verify Android's FGS type-specific requirements and runtime transitions on-device. The app does not use the media playback service type for continuous background music.
- **Permissions declaration:** respond only to permissions/permission groups actually present in the final merged manifest. No broad file/media permission is currently declared; document picker access is user-selected. If a policy form appears for notifications or location, explain the app's actual behavior.

## 3. Store listing and assets

Prepare the listing before submitting a track:

- App title: **Waybell** (check current character limit in Console); category: a suitable Tools or Travel category.
- Short and full descriptions should say that Waybell rings when the phone is within a chosen straight-line radius of a destination, requires location for an armed trip, uses a persistent trip notification, supports place/coordinate entry and system/custom audio, and may be affected by poor GPS reception, tunnels, battery restrictions, and Do Not Disturb/alarm volume. Avoid promising an exact arrival or guaranteed wake-up.
- Supply a 512×512 PNG app icon and a 1024×500 feature graphic, plus required phone screenshots captured from the current release. Use truthful current UI, no simulated Play UI, unsupported claims, or misleading device frames. Check [Google Play asset specifications](https://support.google.com/googleplay/android-developer/answer/9866151) for screenshot dimensions and any additional device-form-factor requirements.
- Set support email and optionally a support website/phone. Make sure listing contact and privacy-policy links work publicly.
- Provide localized text and screenshots only for languages the app supports.

## 4. Test tracks and submit

1. Go to **Test and release → Testing → Internal testing → Create new release**. Configure Play App Signing on the first upload, drag in the signed AAB, add release notes, review warnings, save, and roll out to internal testers. [Release controls and instructions](https://support.google.com/googleplay/android-developer/answer/9859348). A debug install may need to be uninstalled first because its signing certificate differs. This clears local app data. Add testers, install from the opt-in Play link, and verify Play-delivered install/update/signing and actual trip behavior. Resolve pre-launch report findings and crashes.
2. Promote the same reviewed build to **Closed testing** and gather feedback. If the developer account is subject to the 12-testers/14-days rule, keep the required testers opted in for the full continuous window, iterate as needed, then apply for production access with truthful responses about tester engagement and changes made.
3. Consider an **Open testing** stage when appropriate. Check that the production countries/regions, device availability, pricing, listing, content rating, Data safety, privacy policy and declarations are all correct.
4. Create a **Production** release using the tested AAB (or a new AAB with higher version code), enter concise release notes, review the generated APK/device targeting and policy warnings, then submit for review. For the first production release, limit availability to the intended countries and monitor Android vitals and support reports. [Percentage rollouts](https://support.google.com/googleplay/android-developer/answer/6346149) are only available for updates.

## Official references

- [Google Play target API level requirements](https://support.google.com/googleplay/android-developer/answer/11926878)
- [App testing requirements for new personal developer accounts](https://support.google.com/googleplay/android-developer/answer/14151465)
- [Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756) and [Android app signing](https://developer.android.com/studio/publish/app-signing)
- [Google Play user data and Data safety](https://support.google.com/googleplay/android-developer/answer/10787469)
- [Privacy policy requirements](https://support.google.com/googleplay/android-developer/answer/10144311)
- [Declare your app's use of location data](https://support.google.com/googleplay/android-developer/answer/9799150)
- [Minimum scope: foreground location access](https://support.google.com/googleplay/android-developer/answer/17033915)
- [Foreground service requirements](https://support.google.com/googleplay/android-developer/answer/13392821)
- [Prepare your app for review](https://support.google.com/googleplay/android-developer/answer/9859455)
- [Set up your app on the Play Console](https://support.google.com/googleplay/android-developer/answer/9859152)
- [Create and set up your app](https://support.google.com/googleplay/android-developer/answer/9859152)
