---
name: monodot-release
description: Build, publish and verify a new Monodot APK. Use whenever a change to the launcher is ready to hand over, or when the owner asks for the APK.
---

# Releasing a Monodot build

1. **Bump the version.** In `app/build.gradle.kts`, raise `versionCode` by 1 and set the new `versionName`. Change the About line `Text("Monodot X.Y", …)` in `app/src/main/java/com/monodot/launcher/ui/SettingsScreen.kt` to match.

2. **Commit and push to `main`.** The workflow builds on every push:
   ```bash
   git add -A && git commit -m "X.Y: what changed" && git push origin main
   ```

3. **Wait for CI and read any compile errors:**
   ```bash
   R=kelvinc997z-tech/monodot-launcher; sleep 12
   RID=$(gh api "repos/$R/actions/runs?per_page=1" --jq '.workflow_runs[0].id')
   for i in $(seq 1 55); do st=$(gh api repos/$R/actions/runs/$RID --jq '.status+" "+(.conclusion//"")'); [[ $st == completed* ]] && break; sleep 10; done; echo $st
   J=$(gh api repos/$R/actions/runs/$RID/jobs --jq '.jobs[0].id')
   gh api repos/$R/actions/jobs/$J/logs | grep -E "^.{29}(e: |BUILD)" | head -20
   ```
   A line like `e: The daemon has terminated unexpectedly…` is harmless if `BUILD SUCCESSFUL` follows. Fix each `e: file:///…` error and push again.

4. **Download the published APK and check it's the new build.** The release can lag the run by a few seconds:
   ```bash
   H=$(git rev-parse HEAD)
   for i in $(seq 1 20); do T=$(gh api repos/$R/releases/tags/latest --jq .target_commitish); [[ $T == $H ]] && break; sleep 6; done
   A=$(gh api repos/$R/releases/tags/latest --jq '.assets[] | select(.name=="Monodot.apk") | .id')
   gh api -H "Accept: application/octet-stream" repos/$R/releases/assets/$A > Monodot.apk
   python3 -c "import zipfile;z=zipfile.ZipFile('Monodot.apk');d=b''.join(z.read(n) for n in z.namelist() if n.endswith('.dex'));print(b'Monodot X.Y' in d)"
   ```
   It must print `True`.

5. **Hand it over.** The owner downloads `Monodot.apk` from the repo's `latest` release, or gets the file directly, and installs it over the old app. Say what changed and what you couldn't test on a phone.

## Notes

- Never change `applicationId`. Never commit the signing key.
- If the Actions cache `monodot-signing-key-v1` has expired (7 days without a build), the new APK is signed with a new key. Warn the owner that they must uninstall once.
- When patching code with a script, check that each search string matches exactly once before you replace it.
