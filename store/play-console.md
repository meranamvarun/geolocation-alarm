# Waybell 1.2 — Play Console paste-ready notes

Use these entries for package `com.waybell.app`, version 1.2 (versionCode 3). Verify the final merged manifest and release build before submitting; Console questions must match the artifact.

## App content: location permission and foreground service

### Location foreground service declaration

**Feature / user benefit**

Waybell is a one-destination alarm. After the user taps **Set destination alarm**, it checks device location to calculate straight-line distance to the destination and ring when the chosen radius is reached. Location updates continue while the user switches apps or locks the screen so the user can travel without keeping Waybell visible. The user can stop the trip from Waybell or its notification (when notifications are enabled). Tracking ends when the alarm starts or the trip is canceled.

**Why location must continue while the app is not visible**

A destination alarm cannot determine whether the user has reached the selected radius if location checks stop when the screen turns off or Waybell leaves the foreground. This is a user-started, active-trip feature, not continuous or passive location collection. Waybell requests precise and coarse location, has no `ACCESS_BACKGROUND_LOCATION` permission, and does not save a route history. GPS reception, tunnels, Android power restrictions, and a trip already inside the radius affect timing; do not promise a guaranteed or exact arrival alert.

**Reviewer access / steps**

No account or login is needed. On a device with location enabled:

1. Open Waybell and enter a destination (search, coordinates, or a coordinate link); select a radius.
2. Tap **Set destination alarm**, read the in-app location disclosure, choose Continue, and grant precise location.
3. Confirm the ongoing trip notification appears. Lock the screen or switch away from Waybell and confirm the trip remains active.
4. Cancel from the notification, or return to Waybell and cancel. To verify ringing, use a controlled test location that can enter the selected radius; do not rely on travel to a real destination during review.
5. Optional audio path: choose a locally available audio file, arm a trip, trigger the alarm with a controlled location, and dismiss it in Waybell or the notification.

If notification permission is declined, reviewers can still return to Waybell to cancel a trip or dismiss the alarm.

### Media playback foreground service declaration

**Feature / user benefit**

When the destination condition is met, Waybell stops location tracking and plays the selected system alarm or user-selected audio. The media playback foreground service keeps that alarm audible while the screen is locked or the app is not visible, until the user dismisses it. It is used for the ringing alarm, not for continuous background music.

**Why media playback must continue while the app is not visible**

The alarm is the core alert and must remain audible after the user locks the phone or switches apps. Ending playback with the visible activity would defeat the requested destination alarm. Playback ends when the user dismisses the alarm.

**Reviewer access / steps**

No account or login is needed. Complete the location review steps above using a controlled location that causes the alarm to ring. Confirm location tracking has stopped, the alarm remains audible with Waybell in the background or the screen locked, and the notification or app can dismiss it. For the custom-audio path, select a local audio file before arming. Check device alarm volume and Do Not Disturb because system settings can affect audibility.

### Demo video scripts

Record the actual release UI and Android permission/notification surfaces. Show taps and state changes clearly; do not stage an unimplemented screen or imply guaranteed GPS timing.

**Location FGS (about 45–60 seconds):** Open Waybell → enter/select a destination and radius → tap **Set destination alarm** → show the in-app disclosure and Android precise-location prompt → grant → show the ongoing trip notification → lock the screen or switch to another app → show that the trip remains active → return and cancel from the notification (or app).

**Media playback FGS (about 30–45 seconds):** With a destination alarm armed, use a controlled test location to satisfy the radius → show the ringing alarm and that location tracking has ended → lock the screen or switch apps while audio continues → dismiss from the notification (or app). If demonstrating custom audio, first select a local file through the Android picker.

## Data safety: decision points before submitting

Answer for the release artifact, its bundled SDKs, and data flows described in the published privacy policy at https://meranamvarun.github.io/geolocation-alarm/. The policy says typed place-search text is sent to Android's geocoding service, which may process it online; destination coordinates and label can be passed to an external map app when the user taps the map link. Android location/search services, map apps, file providers, Google Play, and email support have their own handling. Do not infer that data is never transmitted merely because Waybell has no app server or analytics SDK.

- **Account and app server:** no account or Waybell app server is described. Confirm the release dependencies and actual network calls before choosing responses.
- **Location:** precise location is used during an armed trip to calculate distance on-device; live readings are processed in memory and not saved as route history. The policy says Waybell does not operate a trip database. Determine whether this is “collected” under the current Play form's definition for data processed only on-device, and answer the form's collection/sharing questions accordingly. If location is treated as collected, disclose the applicable location type, purpose (app functionality), and handling accurately. Do not mark sharing by Waybell based only on another provider's independent processing; account for any transmission or SDK behavior attributable to the app.
- **Place searches:** typed search text is sent to Android's geocoding service and may be processed online, including partial text. Resolve how Play's definitions apply to this platform-service flow; do not omit it from the review of data flows. The policy discloses it.
- **User-selected audio:** the user selects a file through Android's picker. Waybell reads its name and can retain permission to read it; a document provider may retrieve it from cloud storage. The policy says Waybell does not upload the audio to its developer. Assess the actual release behavior and current form definitions before declaring collection or sharing.
- **Local trip record:** destination coordinates, label, radius, alarm state, and sound reference are saved in private app storage for recovery; cancellation/dismissal clears the saved active trip. An abrupt Android stop can leave the record until the app next opens. Reflect local-only handling in responses as applicable.
- **Support email:** if users email support, the developer receives the sender address and message and can respond; deletion can be requested by email. This is user-initiated correspondence outside the app's trip flow.
- **Deletion and security:** answer the form's deletion and security questions only to the extent supported by actual practices. Users can clear app storage or uninstall to remove local app data; this does not delete records independently retained by other providers. Do not promise server-side account/data deletion for a service with no account/server.
- **Final checks:** inspect the merged manifest and release dependencies, verify the policy URL and support mailbox, and reconcile every Console answer with runtime behavior. Revisit the declaration if SDKs, networking, account, or feedback features change.

## Store listing and content rating notes

Use the current text and screenshots in [listing.md](listing.md). The app is a travel utility with one active destination alarm. Describe straight-line distance, location use during an armed trip, custom/system audio, and limitations from GPS reception, tunnels, device restrictions, volume, and Do Not Disturb. Avoid claims of exact arrival or guaranteed wake-up.

For the IARC questionnaire, answer each question based on the actual release and questionnaire wording. The inspected listing/source describe a utility with no ads, account, or user-generated content; verify the shipped app before selecting those answers. Submit the questionnaire and use the rating generated by IARC rather than assigning a rating yourself. Declare the actual target audience. Do not select children unless that is truly the intended audience and the app meets the applicable Families requirements.

## Privacy policy and support

Privacy policy URL: https://meranamvarun.github.io/geolocation-alarm/

Support email shown in the policy: varun.cse.nitap@gmail.com. Verify that the page is publicly reachable and the mailbox receives messages before submission. Keep the public page, in-app policy, listing, and Data safety answers aligned.
