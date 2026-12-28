# Barcode Keyboard

Phone scans a barcode, then types it (plus Enter) on a laptop over Bluetooth.

## Build
1. Open this folder in Android Studio and let Gradle sync (needs internet once).
2. Plug in an Android 9+ phone with USB debugging on, then press Run.

## Pair
1. If the phone and laptop are already paired, remove the pairing on both.
2. Open the app and allow the permissions. Wait for "Ready".
3. Tap "Make phone discoverable".
4. On the laptop, add a Bluetooth device and pick the phone.
5. If the app doesn't show "Connected", tap "Connect to paired laptop".

## Use
Click into any text box on the laptop and point the phone at a barcode.
Keep the app open on screen.

## Limits
- Assumes a US keyboard layout on the laptop.
- Only printable ASCII, Tab and Enter are typed; other characters are skipped.
- Some phone makers disable the Bluetooth keyboard (HID Device) profile.
  If the status never reaches "Ready", try another phone.
