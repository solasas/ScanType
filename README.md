# ScanType

Turn your Android phone into a wireless barcode scanner. Point it at a barcode and
ScanType types the text on your laptop over Bluetooth, followed by Enter.

- **Nothing to install on the laptop.** It sees the phone as an ordinary Bluetooth keyboard.
- **Works offline.** No server, account or analytics, and the app has no internet permission.
- **Clear results.** If a scan can't be sent, the app says why.

## What you need

- A phone with Android 9 or newer. ScanType uses the phone's Bluetooth keyboard (HID Device)
  profile. If the phone maker removed it, version 2.1 and newer use Bluetooth Low Energy instead.
- A laptop with Bluetooth, using a US keyboard layout.

| Phone | Android | Laptop | Pairing and typing |
|---|---|---|---|
| realme RMX3360 | 13 | macOS | Confirmed with version 1.0, not re-tested since |
| realme 5 (RMX1911) | 10 | macOS | Works with 2.1, using Bluetooth Low Energy |
| HONOR 9X (STK-L22) | 10 | macOS | Paired, but the Mac's Bluetooth crashed while connecting (2.0) |

Windows and Linux laptops have not been tested yet.

## Install

### Download the APK

1. On your phone, open the [latest release](https://github.com/solasas/ScanType/releases/latest)
   and download the `.apk` file listed under **Assets**.
2. Open the downloaded file. If asked, allow your browser or file manager to install apps.
3. If Play Protect warns about an unknown developer, choose to install anyway. This is
   normal for apps from outside the Play Store.
4. Open **ScanType** and allow the camera and, on Android 12 or newer, Nearby devices.

The current APK is a debug-signed test build. A later release-signed version will require
uninstalling this one first.

### Install from a computer

Turn on **USB debugging** in the phone's Developer options, connect it by USB, then run this
in the folder containing the APK:

```bash
adb install -r ScanType-2.0-debug.apk
```

## Pair with your laptop

You only need to do this once per laptop.

1. If the phone and laptop are already paired, remove the pairing on both.
2. Turn on Bluetooth on both devices and open ScanType on the phone.
3. Tap **Pair** and allow the phone to be discoverable.
4. On the laptop, open the Bluetooth settings and connect to the phone. It appears under
   the phone's own Bluetooth name, not "ScanType".
   - **macOS:** System Settings > Bluetooth > Nearby Devices
   - **Windows 11:** Settings > Bluetooth & devices > Add device > Bluetooth
5. Check that the codes match, then accept on both devices.
6. If ScanType doesn't show **Connected**, tap **Connect** and choose the laptop.

If macOS opens Keyboard Setup Assistant, close it.

**If ScanType shows no Pair button,** the phone is using Bluetooth Low Energy, and the laptop has to
start the connection. Close the phone's Bluetooth settings, keep ScanType open, and connect to the
phone from the laptop's Bluetooth settings. After that it reconnects by itself, usually within
10 seconds of opening ScanType.

## Use

1. Click into any text box on the laptop.
2. Point the phone at a barcode or QR code.
3. The text is typed, followed by Enter, and the phone shows **Typed on laptop**.

To scan the same code again, move it out of view for two seconds first. Keep ScanType open on
screen: Android disconnects the keyboard when you switch apps or lock the phone.

## Troubleshooting

| Problem | Try this |
|---|---|
| **Phone not supported** | The phone can't act as a Bluetooth keyboard. Try another phone. |
| **Keyboard unavailable** | Close other apps that use the phone as a keyboard or mouse, then tap **Try again**. |
| Paired but won't connect | Keep ScanType open and tap **Connect**. If that fails, remove the pairing on both devices and pair again. |
| Disconnected after switching apps | Return to ScanType and tap **Connect**. With Bluetooth Low Energy, wait a few seconds; if nothing happens, press Home and reopen ScanType. |
| Connected in the laptop's settings, but not in ScanType | The laptop paired with the phone itself, not its keyboard. Remove the pairing on both, close the phone's Bluetooth settings and pair again with ScanType open. |
| Wrong symbols are typed | Set the laptop's keyboard layout to US. |
| **Not sent: can't type…** | The code contains a character outside the US layout, so nothing was sent. |

## Limits

- Only printable ASCII characters, Tab and Enter can be typed.
- Scans are not saved, and Enter is always added after each one.
- It only reconnects automatically when using Bluetooth Low Energy.

## Build from source

You need JDK 17 or newer and the Android SDK with platform 35. Set `ANDROID_HOME` to your SDK
folder, or open the project in Android Studio.

```bash
git clone https://github.com/solasas/ScanType.git
cd ScanType
./gradlew assembleDebug
```

The APK is saved to `app/build/outputs/apk/debug/app-debug.apk`. To install it on a connected
phone, run `./gradlew installDebug`. On Windows, use `gradlew.bat` instead of `./gradlew`.

Built with Kotlin, Jetpack Compose, CameraX and the bundled ML Kit barcode model.
