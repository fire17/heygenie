"""Offline fail-closed tests for the artifact verifier; only synthetic files/tools."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

VERIFY = Path(__file__).with_name('verify-apks.sh')


class VerifierTests(unittest.TestCase):
    def run_case(self, case):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / 'tools').mkdir()
            (root / 'genie').mkdir()
            (root / 'watch').mkdir()
            permission = "uses-permission: name='android.permission.INTERNET'\n"
            (root / 'permissions-baseline.txt').write_text(permission)
            (root / 'watch/permissions-baseline.txt').write_text(permission)
            for name, version, code in [('genie', '0.5.54', 60), ('watch', '0.1.0', 100001)]:
                (root / name / 'build.gradle.kts').write_text(f'versionName = "{version}"\nversionCode = {code}\n')
            for name in ('phone.apk', 'watch.apk'):
                (root / name).write_bytes(b'fixture')
            (root / 'tools/apksigner').write_text('''#!/bin/sh
if [ "$CASE" = cert_error ]; then exit 9; fi
if [ "$CASE" = bad_cert ]; then echo 'Signer #1 certificate SHA-256 digest: wrong';
else echo 'Signer #1 certificate SHA-256 digest: fixture-digest'; fi
''')
            (root / 'tools/aapt2').write_text('''#!/bin/sh
if [ "$CASE" = badging_error ]; then exit 9; fi
if [ "$CASE" = empty_badging ]; then exit 0; fi
case "$3" in
*phone.apk) name=0.5.54; code=60;;
*) name=0.1.0; code=100001;;
esac
if [ "$CASE" = wrong_version ]; then code=1; fi
printf "package: name='com.fire17.genie' versionCode='%s' versionName='%s'\\n" "$code" "$name"
echo "uses-permission: name='android.permission.INTERNET'"
if [ "$CASE" = extra_permission ] || [ "$CASE" = forbidden ]; then
 echo "uses-permission: name='android.permission.INSTALL_PACKAGES'"
fi
''')
            for tool in (root / 'tools').iterdir():
                tool.chmod(0o755)
            if case == 'missing_baseline':
                (root / 'permissions-baseline.txt').unlink()
            if case == 'forbidden':
                # Even if a forbidden permission were added to BOTH baselines, it must still fail.
                for path in (root / 'permissions-baseline.txt', root / 'watch/permissions-baseline.txt'):
                    path.write_text(permission + "uses-permission: name='android.permission.INSTALL_PACKAGES'\n")
            env = dict(os.environ, BT=str(root / 'tools'), CERT_SHA256='fixture-digest', CASE=case)
            result = subprocess.run(['bash', str(VERIFY), 'phone.apk', 'watch.apk'], cwd=root,
                                    env=env, capture_output=True, text=True, timeout=20)
            return result.returncode, result.stdout + result.stderr

    def test_valid_artifacts(self):
        rc, output = self.run_case('valid')
        self.assertEqual(rc, 0, output)

    def test_failures_never_pass(self):
        for case in ('cert_error', 'bad_cert', 'badging_error', 'empty_badging',
                     'wrong_version', 'missing_baseline', 'extra_permission', 'forbidden'):
            with self.subTest(case=case):
                rc, output = self.run_case(case)
                self.assertNotEqual(rc, 0, output)


if __name__ == '__main__':
    unittest.main()
