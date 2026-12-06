#!/usr/bin/env python3
"""Connect the CI source-built native libraries to Gradle's checksum checks."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess


ROOT = Path(__file__).resolve().parents[1]


def sha256(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def pinned_commit(path: Path, expected: str) -> str:
    actual = subprocess.check_output(["git", "-C", str(path), "rev-parse", "HEAD"], text=True).strip()
    if actual != expected:
        raise ValueError(f"Unexpected source revision in {path.name}: {actual}")
    return actual


def script_pin(script: Path, var: str) -> str:
    matches = re.findall(rf"^{re.escape(var)}=([0-9a-f]{{40}})\s*$", script.read_text(encoding="utf-8"), re.MULTILINE)
    if len(matches) != 1:
        raise ValueError(f"Expected exactly one {var} pin in {script.relative_to(ROOT)}")
    return matches[0]


def main() -> None:
    work = ROOT / ".codex-artifacts/ci-native"
    azookey = work / "azookey"
    translate = work / "translate"
    azookey_commit = script_pin(ROOT / "tools/azookey/build-android.sh", "COMMIT")
    dict_azookey_commit = script_pin(ROOT / "tools/azookey/build-dictionary.sh", "COMMIT")
    if azookey_commit != dict_azookey_commit:
        raise ValueError(f"Mismatched azooKey COMMIT pins: {azookey_commit} vs {dict_azookey_commit}")
    dictionary_commit = script_pin(ROOT / "tools/azookey/build-dictionary.sh", "DICTIONARY_COMMIT")
    slimt_commit = script_pin(ROOT / "tools/offline_translate/build-android.sh", "COMMIT")
    revisions = {
        "azookey": pinned_commit(azookey / "akkc-lite", azookey_commit),
        "dictionary": pinned_commit(
            azookey / "akkc-lite/Sources/KanaKanjiConverterModuleWithDefaultDictionary/azooKey_dictionary_storage",
            dictionary_commit),
        "slimt": pinned_commit(translate / "slimt", slimt_commit),
    }
    libraries = {
        "azookey": azookey / "out/arm64-v8a/libCyAzooKey.so",
        "translate": translate / "out/arm64-v8a/libcytranslate.so",
    }
    hashes = {}
    for name, path in libraries.items():
        with path.open("rb") as stream:
            header = stream.read(20)
        if header[:6] != b"\x7fELF\x02\x01" or header[16:20] != b"\x03\x00\xb7\x00":
            raise ValueError(f"Not an ARM64 ELF shared library: {path}")
        hashes[name] = sha256(path)
    dictionaries = list(azookey.glob("azookey-louds-mozc-*.zip"))
    if len(dictionaries) != 1:
        raise ValueError("Expected one source-built Mozc supplement archive")
    dictionary = dictionaries[0]
    dictionary_hash = sha256(dictionary)
    if dictionary.name != f"azookey-louds-mozc-{dictionary_hash[:8]}.zip":
        raise ValueError("Source-built dictionary filename checksum mismatch")
    shutil.copyfile(dictionary, azookey / "out" / dictionary.name)
    properties = {
        "cyime.nativeAbis": "arm64-v8a",
        "cyime.azookeyLibDir": (azookey / "out").as_posix(),
        "cyime.translateLibDir": (translate / "out").as_posix(),
        "cyime.azookeyLibrarySha256.arm64-v8a": hashes["azookey"],
        "cyime.translateLibrarySha256.arm64-v8a": hashes["translate"],
        "cyime.azookeyLoudsZipSha256": dictionary_hash,
    }
    # These per-run checksums describe new source builds, not replacement downloads.
    # prepareJapaneseDictionaries still verifies the original pinned merged content hash.
    with (ROOT / "gradle.properties").open("a", encoding="utf-8") as output:
        output.write("\n# Runtime dependencies built from pinned sources in this CI run.\n")
        output.writelines(f"{key}={value}\n" for key, value in properties.items())
    manifest = {
        "source_commits": revisions, "abi": "arm64-v8a",
        "library_sha256": hashes, "dictionary_archive_sha256": dictionary_hash,
    }
    output = ROOT / "build/aosp-release"
    output.mkdir(parents=True, exist_ok=True)
    (output / "native-source-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
