#!/usr/bin/env bash
# Builds the signed Fuzzy release APK for store upload.
# Uses ~/fuzzy-release.jks (or $FUZZY_KEYSTORE). If it doesn't exist yet, it's created.
# The password is typed here and only passed through the environment; it's never written to disk.
set -euo pipefail
cd "$(dirname "$0")/.."

export FUZZY_KEYSTORE="${FUZZY_KEYSTORE:-$HOME/fuzzy-release.jks}"
export FUZZY_KEY_ALIAS="${FUZZY_KEY_ALIAS:-fuzzy}"

if [[ ! -f "$FUZZY_KEYSTORE" ]]; then
  echo "No keystore at $FUZZY_KEYSTORE — creating Fuzzy's release key."
  echo "Pick a strong password (6+ characters) and keep it safe: every future update needs this key and password."
  read -r -s -p "New keystore password: " FUZZY_KEYSTORE_PASSWORD; echo
  read -r -s -p "Repeat password: " confirm; echo
  [[ "$FUZZY_KEYSTORE_PASSWORD" == "$confirm" ]] || { echo "Passwords don't match."; exit 1; }
  (( ${#FUZZY_KEYSTORE_PASSWORD} >= 6 )) || { echo "Password must be at least 6 characters."; exit 1; }
  export FUZZY_KEYSTORE_PASSWORD
  keytool -genkeypair -keystore "$FUZZY_KEYSTORE" -storetype PKCS12 -alias "$FUZZY_KEY_ALIAS" \
    -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Fuzzy, O=Fuzzy" \
    -storepass:env FUZZY_KEYSTORE_PASSWORD -keypass:env FUZZY_KEYSTORE_PASSWORD
  echo "Created $FUZZY_KEYSTORE — back this file up now (with its password)."
else
  read -r -s -p "Password for $FUZZY_KEYSTORE: " FUZZY_KEYSTORE_PASSWORD; echo
  export FUZZY_KEYSTORE_PASSWORD
fi
export FUZZY_KEY_PASSWORD="${FUZZY_KEY_PASSWORD:-$FUZZY_KEYSTORE_PASSWORD}"

rm -f app/build/outputs/apk/release/*.apk
./gradlew :app:assembleRelease -q

apk=app/build/outputs/apk/release/app-release.apk
[[ -f "$apk" ]] || { echo "No signed APK was produced (check the keystore settings)."; exit 1; }
sdk=$(sed -n 's/^sdk.dir=//p' local.properties)
apksigner=$(ls -d "$sdk"/build-tools/*/apksigner | tail -1)
"$apksigner" verify "$apk"
version=$(sed -n 's/.*"versionName": "\(.*\)".*/\1/p' app/build/outputs/apk/release/output-metadata.json)
out="$HOME/Desktop/Fuzzy-$version.apk"
cp "$apk" "$out"
echo "Signed and verified: $out"
