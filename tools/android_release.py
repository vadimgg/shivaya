"""Build and sign an Android release APK, then optionally publish it to GitHub."""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from urllib.parse import urlsplit


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def find_apksigner():
    tool = os.environ.get("APKSIGNER") or shutil.which("apksigner")
    if tool:
        return tool
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if sdk:
        tools = sorted(Path(sdk).glob("build-tools/*/apksigner"))
        if tools:
            return str(tools[-1])
    raise SystemExit("Install Android SDK Build Tools and set ANDROID_HOME, or set APKSIGNER.")


def release_notes(version):
    changelog = Path("CHANGELOG.md").read_text(encoding="utf-8")
    for section in re.split(r"^## ", changelog, flags=re.MULTILINE):
        if section.startswith(f"[{version}]"):
            notes = section.partition("\n")[2].strip()
            if notes:
                return notes
    raise SystemExit(f"Add a nonempty [{version}] entry to CHANGELOG.md.")


def github_origin():
    origin = git("remote", "get-url", "--push", "origin")
    if origin.startswith("git@"):
        origin = "ssh://" + origin.replace(":", "/", 1)
    url = urlsplit(origin)
    path = url.path.strip("/").removesuffix(".git")
    if url.hostname is None or path.count("/") != 1:
        raise SystemExit("Configure origin with a GitHub SSH or HTTPS URL.")
    return f"{url.hostname}/{path}"


def sign_apk(apksigner, unsigned, apk, keystore):
    apk.parent.mkdir(parents=True, exist_ok=True)
    signing_args = ["sign", "--ks", str(keystore)]
    if alias := os.environ.get("KEY_ALIAS"):
        signing_args += ["--ks-key-alias", alias]
    if password_file := os.environ.get("KEYSTORE_PASSWORD_FILE"):
        signing_args += ["--ks-pass", f"file:{Path(password_file).expanduser()}"]

    with tempfile.TemporaryDirectory(dir=apk.parent) as staging:
        candidate = Path(staging) / apk.name
        subprocess.run([apksigner, *signing_args, "--out", str(candidate), str(unsigned)], check=True)
        subprocess.run([apksigner, "verify", str(candidate)], check=True)
        candidate.replace(apk)
    print(f"Signed and verified {apk}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--publish", action="store_true", help="Push the branch and tag and publish the APK.")
    args = parser.parse_args()

    config = Path(os.environ.get("XDG_CONFIG_HOME", Path.home() / ".config")) / "shivaya"
    keystore = Path(os.environ.get("KEYSTORE", config / "android-release.p12")).expanduser()
    if not keystore.is_file():
        raise SystemExit("Set KEYSTORE to your Android release keystore. See README.md.")
    apksigner = find_apksigner()

    subprocess.run(
        ["./gradlew", ":app:assembleRelease", "-PsignReleaseWithDebugKey=false"],
        cwd="android",
        check=True,
    )
    outputs = Path("build/android/app/outputs/apk/release")
    [artifact] = json.loads((outputs / "output-metadata.json").read_text())["elements"]
    version = artifact["versionName"]
    apk = Path("build/releases") / f"shivaya-{version}.apk"

    if args.publish:
        if git("status", "--porcelain"):
            raise SystemExit("Commit release changes before publishing.")
        tag = f"v{version}"
        tag_ref = f"refs/tags/{tag}"
        if tag not in git("tag", "--points-at", "HEAD").splitlines():
            raise SystemExit(f"Tag {tag} must point to the release commit checked out at HEAD.")
        notes = release_notes(version)
        repo = github_origin()
        branch = git("symbolic-ref", "HEAD")

    sign_apk(apksigner, outputs / artifact["outputFile"], apk, keystore)

    if args.publish:
        subprocess.run(["git", "push", "--atomic", "--set-upstream", "origin", branch, tag_ref], check=True)
        command = ["gh", "release", "create", tag, str(apk), "--repo", repo, "--verify-tag",
                   "--title", f"Shivaya {version}", "--notes-file", "-"]
        if "-" in version:
            command.append("--prerelease")
        subprocess.run(command, input=notes + "\n", text=True, check=True)


if __name__ == "__main__":
    main()
