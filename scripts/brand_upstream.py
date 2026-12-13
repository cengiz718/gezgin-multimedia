#!/usr/bin/env python3
"""Apply Gezgin Multimedia branding and its compatible default CloudStream repository."""
from pathlib import Path
import re
import sys

root = Path(sys.argv[1]).resolve()
checks = []

def replace_once(path, old, new):
    file = root / path
    data = file.read_text(encoding="utf-8")
    count = data.count(old)
    if count != 1:
        raise SystemExit(f"Expected exactly one match in {path}, found {count}")
    file.write_text(data.replace(old, new, 1), encoding="utf-8")
    checks.append(path)

# App identity: preserve the original Android namespace and all existing feature code.
replace_once(
    "app/build.gradle.kts",
    'applicationId = "com.rk.cloudstreamx"',
    'applicationId = "com.gezgin.multimedia"',
)
replace_once(
    "app/src/main/res/values/strings.xml",
    '<string name="app_name">CloudX</string>',
    '<string name="app_name">Gezgin Multimedia</string>',
)
replace_once(
    "app/src/prerelease/res/values/strings.xml",
    '<string name="app_name">CloudStream X</string>',
    '<string name="app_name">Gezgin Multimedia</string>',
)

# CloudStream accepts CloudStream repository.json manifests, not Nuvio addon manifests.
# Add the compatible BigBullApp CloudStream repository without overwriting user repositories.
vm = root / "app/src/main/java/com/lagradost/cloudstream3/ui/settings/extensions/ExtensionsViewModel.kt"
data = vm.read_text(encoding="utf-8")
old1 = """val urls = (getKey<Array<RepositoryData>>(REPOSITORIES_KEY)
            ?: emptyArray()) + PREBUILT_REPOSITORIES"""
new1 = """val urls = (getKey<Array<RepositoryData>>(REPOSITORIES_KEY)
            ?: emptyArray()) + PREBUILT_REPOSITORIES + arrayOf(
            RepositoryData("BigBullApp", "https://repo.bigbullapp.com/repo.json"),
            RepositoryData("WioSpor", "https://raw.githubusercontent.com/Wiojelt/WioSpor/main/repo.json"),
            RepositoryData("MRC", "https://raw.githubusercontent.com/lepotane/MRC-builds/builds/repo.json"),
            RepositoryData("WioAnime", "https://raw.githubusercontent.com/Wiojelt/WioAnime/builds/repo.json"),
            RepositoryData("MegaWio", "https://raw.githubusercontent.com/Wiojelt/WioLand/builds/repo.json"),
            RepositoryData("TurkSinema", "https://raw.githubusercontent.com/Wiojelt/TurkSinema/main/repo.json"),
            RepositoryData("WioSinema", "https://raw.githubusercontent.com/Wiojelt/WioSinema/builds/repo.json")
        )"""
old2 = """private fun repos() = (getKey<Array<RepositoryData>>(REPOSITORIES_KEY)
        ?: emptyArray()) + PREBUILT_REPOSITORIES"""
new2 = """private fun repos() = (getKey<Array<RepositoryData>>(REPOSITORIES_KEY)
        ?: emptyArray()) + PREBUILT_REPOSITORIES + arrayOf(
        RepositoryData("BigBullApp", "https://repo.bigbullapp.com/repo.json"),
        RepositoryData("WioSpor", "https://raw.githubusercontent.com/Wiojelt/WioSpor/main/repo.json"),
        RepositoryData("MRC", "https://raw.githubusercontent.com/lepotane/MRC-builds/builds/repo.json")
        RepositoryData("WioAnime", "https://raw.githubusercontent.com/Wiojelt/WioAnime/builds/repo.json"),
        RepositoryData("MegaWio", "https://raw.githubusercontent.com/Wiojelt/WioLand/builds/repo.json"),
    )"""
if data.count(old1) != 1 or data.count(old2) != 1:
    raise SystemExit("Repository integration anchor mismatch; source may have changed")
data = data.replace(old1, new1, 1).replace(old2, new2, 1)
vm.write_text(data, encoding="utf-8")
checks.append(str(vm.relative_to(root)))

print("Gezgin branding applied:", ", ".join(checks))
