---
name: monodot-release
description: Build, publish and verify a new Monodot APK. Use whenever a change to the launcher is ready to hand over, or when the owner asks for the APK.
---

# Releasing a Monodot build

1. **Bump the version.** In `app/build.gradle.kts`, raise `versionCode` by 1 and set the new `versionName`. Change the About line `Text("Monodot X.Y", …)` in `app/src/main/java/com/monodot/launcher/ui/SettingsScreen.kt` to match.

2. **Try it on the emulator first. Never skip this.** Push the exact commit you will ship to a `check/<topic>` branch. The "Emulator check" workflow installs the release APK on an emulator, runs `tools/emulator/check.sh` (phone 1177x2576 and tablet 1600x2560, App drawer and Home screen only, upright, sideways, a drag, back upright, a cold start sideways) and publishes the screenshots and layout dumps as the `emulator-check-check-<topic>` pre-release (one per branch):
   ```bash
   git push origin HEAD:check/<topic>
   # wait for the "Emulator check" run on that branch, then:
   J=$(gh api repos/$R/actions/runs/$RID/jobs --jq '.jobs[0].id')
   gh api repos/$R/actions/jobs/$J/logs | grep -E "SAME|DIFF|CRASH|RESULT"
   A=$(gh api repos/$R/releases/tags/emulator-check-check-<topic> --jq '.assets[0].id')
   gh api -H "Accept: application/octet-stream" repos/$R/releases/assets/$A > emulator-check.zip
   ```
   It must say `RESULT: ALL SAME` with no `CRASH` and no `OVERLAP` line (something tappable under the camera notch). Open the pictures and look at them. Add checks to `tools/emulator/check.sh` for what the change touches. Fix and run again until it passes. A build that only compiles is not ready.

3. **Commit and push to `main`.** The workflow builds on every push:
   ```bash
   git add -A && git commit -m "X.Y: what changed" && git push origin main
   ```

4. **Wait for CI and read any compile errors:**
   ```bash
   R=kelvinc997z-tech/monodot-launcher; sleep 12
   RID=$(gh api "repos/$R/actions/runs?per_page=1" --jq '.workflow_runs[0].id')
   for i in $(seq 1 55); do st=$(gh api repos/$R/actions/runs/$RID --jq '.status+" "+(.conclusion//"")'); [[ $st == completed* ]] && break; sleep 10; done; echo $st
   J=$(gh api repos/$R/actions/runs/$RID/jobs --jq '.jobs[0].id')
   gh api repos/$R/actions/jobs/$J/logs | grep -E "^.{29}(e: |BUILD)" | head -20
   ```
   A line like `e: The daemon has terminated unexpectedly…` is harmless if `BUILD SUCCESSFUL` follows. Fix each `e: file:///…` error and push again.

5. **Download the published APK and check it's the new build.** The release can lag the run by a few seconds:
   ```bash
   H=$(git rev-parse HEAD)
   for i in $(seq 1 20); do T=$(gh api repos/$R/releases/tags/latest --jq .target_commitish); [[ $T == $H ]] && break; sleep 6; done
   A=$(gh api repos/$R/releases/tags/latest --jq '.assets[] | select(.name=="Monodot.apk") | .id')
   gh api -H "Accept: application/octet-stream" repos/$R/releases/assets/$A > Monodot.apk
   python3 -c "import zipfile;z=zipfile.ZipFile('Monodot.apk');d=b''.join(z.read(n) for n in z.namelist() if n.endswith('.dex'));print(b'Monodot X.Y' in d)"
   ```
   It must print `True`.

6. **Hand it over.** The owner downloads `Monodot.apk` from the repo's `latest` release, or gets the file directly, and installs it over the old app. Say what changed, what the emulator run checked, and what it couldn't.

## Notes

- Never change `applicationId`. Never commit the signing key.
- If the Actions cache `monodot-signing-key-v1` has expired (7 days without a build), the new APK is signed with a new key. Warn the owner that they must uninstall once.
- When patching code with a script, check that each search string matches exactly once before you replace it.
