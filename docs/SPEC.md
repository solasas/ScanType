# Product spec

## Goal
Scan a barcode on an Android phone and have its text appear in the focused text box
on a paired laptop, with no server and no laptop software.

## Version 1 requirements
1. **Pairing:** guided first-time setup with clear steps for the laptop.
2. **Connection:** state always visible; reconnect to the last laptop automatically.
3. **Unsupported phone:** if the HID Device profile is missing, explain it plainly.
4. **Scanning:** QR, Data Matrix, EAN-13/8, UPC-A/E, Code 128, Code 39 and ITF; torch toggle.
5. **Duplicates:** one scan sends once. The same code sends again only after leaving view.
6. **Feedback:** vibration and optional beep, with distinct success and failure signals.
7. **Suffix:** Enter (default), Tab or none, plus an optional prefix.
8. **Characters:** US layout first. If a code has an untypeable character, send nothing and say so.
9. **History:** last 500 scans, stored on the phone, with resend, copy and clear.
10. **Offline scans:** when disconnected, save as "not sent". Never send later without a tap.
11. **Permissions:** explain why each is needed; handle denial and "don't ask again".
12. **Accessibility:** TalkBack labels, 48dp targets, light and dark themes.

## Targets to measure on a real phone
- Under 1 second from code in view to text on the laptop, for a 13-digit code.
- 100 consecutive scans with no missing, repeated or wrong characters.
- Reconnects within 10 seconds of returning to Bluetooth range.

## Test matrix (fill in)
| Phone | Android | Laptop OS | Pair | Type | Reconnect |
|---|---|---|---|---|---|
| | | Windows 11 | | | |
| | | macOS | | | |

## Out of scope for version 1
iPhone, laptop companion app, cloud sync, multiple laptops at once.
