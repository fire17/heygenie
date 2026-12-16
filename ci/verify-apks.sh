#!/usr/bin/env bash
# Fail closed: badging extraction, permission comparison, versions and signing identity.
set -euo pipefail
: "${BT:?Set BT to an Android build-tools directory}"
: "${CERT_SHA256:?Set the pinned release certificate digest}"
PHONE=${1:-out/genie/outputs/apk/release/genie-release.apk}
WATCH=${2:-out/watch/outputs/apk/release/watch-release.apk}
for tool in apksigner aapt2; do
  test -x "$BT/$tool" || { echo "Missing verifier: $tool" >&2; exit 1; }
done
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
for kind in phone watch; do
  if [ "$kind" = phone ]; then apk=$PHONE; baseline=permissions-baseline.txt; module=genie;
  else apk=$WATCH; baseline=watch/permissions-baseline.txt; module=watch; fi
  test -s "$apk" && test -s "$baseline" || { echo "Missing APK or baseline: $kind" >&2; exit 1; }
  "$BT/apksigner" verify --print-certs "$apk" > "$WORK/$kind.cert" || exit 1
  digest=$(awk '/certificate SHA-256 digest:/ {print $NF; exit}' "$WORK/$kind.cert")
  [ "$digest" = "$CERT_SHA256" ] || { echo "Wrong release certificate: $kind" >&2; exit 1; }
  "$BT/aapt2" dump badging "$apk" > "$WORK/$kind.badging" || exit 1
  test -s "$WORK/$kind.badging" || { echo "Empty APK metadata: $kind" >&2; exit 1; }
  grep '^uses-permission' "$WORK/$kind.badging" > "$WORK/$kind.permissions" || exit 1
  LC_ALL=C sort "$baseline" > "$WORK/$kind.expected"
  LC_ALL=C sort "$WORK/$kind.permissions" > "$WORK/$kind.actual"
  diff -u "$WORK/$kind.expected" "$WORK/$kind.actual" || exit 1
  # Avoid grep -q producer SIGPIPE and distinguish verifier errors from no match.
  status=0
  grep -Ei 'BIND_ACCESSIBILITY|MEDIA_PROJECTION|INSTALL_PACKAGES' "$WORK/$kind.permissions" > "$WORK/$kind.forbidden" || status=$?
  if [ "$status" -eq 0 ]; then
    echo "Forbidden permission: $kind" >&2; exit 1
  elif [ "$status" -ne 1 ]; then
    echo "Permission verifier failed: $kind" >&2; exit 1
  fi
  python3 - "$module/build.gradle.kts" "$WORK/$kind.badging" "$WORK/$kind.version" <<'PY'
import pathlib,re,sys
source=pathlib.Path(sys.argv[1]).read_text()
meta=pathlib.Path(sys.argv[2]).read_text()
def one(pattern,text):
    matches=re.findall(pattern,text,re.M)
    if len(matches)!=1: raise SystemExit('Missing/ambiguous version metadata')
    return matches[0]
expected_name=one(r'^\s*versionName\s*=\s*"([^"]+)"',source)
expected_code=one(r'^\s*versionCode\s*=\s*(\d+)',source)
package=one(r"^package: (.+)$",meta)
name=one(r"\bversionName='([^']+)'",package)
code=one(r"\bversionCode='(\d+)'",package)
app_id=one(r"^name='([^']+)'",package)
if app_id!='com.fire17.genie' or (name,code)!=(expected_name,expected_code):
    raise SystemExit('Package/version mismatch')
if not re.fullmatch(r'[0-9]+(?:\.[0-9]+){2}',name): raise SystemExit('Unsafe release filename')
pathlib.Path(sys.argv[3]).write_text(name)
print(f'{sys.argv[1]} verified: {name} / {code}')
PY
done
mkdir -p dist
cp "$PHONE" "dist/genie-$(cat "$WORK/phone.version").apk"
cp "$WATCH" "dist/genie-watch-$(cat "$WORK/watch.version").apk"
(cd dist && sha256sum -- ./*.apk > SHA256SUMS)
