# Build stages for Claude Code

Paste one stage at a time. Move on only when its check passes. Use /clear between stages.

## 1. Prove the risky part
> Read CLAUDE.md and docs/SPEC.md. Set up git, a .gitignore and the Gradle wrapper, then get the
> prototype to compile, fixing whatever is broken. Don't add features. Check that the app still
> runs with INTERNET removed from the manifest. Then give me exact steps to test Bluetooth typing
> on my phone and laptop.

**Check:** a scanned code appears in Notepad. If your phone doesn't support HID, stop here and
change phone or approach.

## 2. Plan the architecture (use plan mode: Shift+Tab)
> Propose a plan to move the prototype to the architecture in CLAUDE.md, with Compose, ViewModels
> and StateFlow. List files, dependencies and risks. Don't write code until I approve.

**Check:** you understand and agree with the plan.

## 3. Core logic with tests
> Implement the approved plan for the hid and scan packages. Write unit tests for every printable
> ASCII character, untypeable characters, prefix and suffix, duplicate filtering, and
> connection state changes, including disconnecting halfway through typing.

**Check:** tests pass, and stage 1's phone test still works.

## 4. Screens
> Build the setup, scanner, history and settings screens from the spec, including permission
> denial, Bluetooth off, unsupported phone and disconnected states. Material 3, light and dark.

**Check:** try each error state on the phone.

## 5. Reliability
> Implement automatic reconnect. Handle app backgrounding, screen lock, Bluetooth toggling and
> laptop sleep. Then give me a checklist to measure the targets in docs/SPEC.md.

**Check:** fill in the test matrix with real results.

## 6. Review
> Review the whole project as a senior Android engineer who didn't write it. Look for threading
> bugs, leaks, lifecycle errors, privacy issues and unmet spec items. Rank the findings and fix
> the serious ones after I confirm.

## 7. Release
> Add GitHub Actions for build, tests and lint. Set up R8, an app icon, versioning and release
> signing that reads secrets from outside the repo. Draft a privacy policy and Play Store listing.
> Check current Play Store target SDK rules first.

**Check:** install the signed release build and repeat the 100-scan test.
