# ScanType

Phone scans a barcode, then types it (plus Enter) on a laptop over Bluetooth.

## Build
1. Open this folder in Android Studio and let Gradle sync (needs internet once).
2. Plug in an Android 9+ phone with USB debugging on, then press Run.

## Pair
1. If the phone and laptop are already paired, remove the pairing on both.
2. Open the app and allow the permissions. Wait for "Not connected" with the Pair and Connect buttons.
3. Tap "Pair" and allow the phone to be discoverable.
4. On the laptop, add a Bluetooth device and pick the phone.
5. If the app doesn't show "Connected", tap "Connect" and choose the laptop.

## Use
Click into any text box on the laptop and point the phone at a barcode.
Keep the app open on screen.

## Limits
- Assumes a US keyboard layout on the laptop.
- Only printable ASCII, Tab and Enter can be typed. If a code contains anything else,
  nothing is sent and the app says why.
- Some phone makers disable the Bluetooth keyboard (HID Device) profile.
  If the app says "Phone not supported", try another phone.
# ScanType
