#!/usr/bin/env python3
"""Apply Gezgin Multimedia branding, repositories, and its black-gold color theme."""
from pathlib import Path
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

# Black-gold palette only: no layouts, navigation, player, or feature logic changes.
palette = [
    ('<color name="colorPrimary">#FA823D</color>', '<color name="colorPrimary">#D4AF37</color>'),
    ('<color name="colorPrimaryDark">#E6732E</color>', '<color name="colorPrimaryDark">#A98218</color>'),
    ('<color name="colorAccent">#F57E3B</color>', '<color name="colorAccent">#F2D675</color>'),
    ('<color name="primaryGrayBackground">#2B2C30</color>', '<color name="primaryGrayBackground">#17140D</color>'),
    ('<color name="primaryBlackBackground">#111111</color>', '<color name="primaryBlackBackground">#090806</color>'),
    ('<color name="iconGrayBackground">#1C1C20</color>', '<color name="iconGrayBackground">#100E09</color>'),
    ('<color name="boxItemBackground">#161616</color>', '<color name="boxItemBackground">#201B10</color>'),
    ('<color name="iconColor">#9ba0a6</color>', '<color name="iconColor">#D4AF37</color>'),
    ('<color name="colorSearch">#303135</color>', '<color name="colorSearch">#201B10</color>'),
]
for old, new in palette:
    replace_once("app/src/main/res/values/colors.xml", old, new)

# CloudStream-compatible built-in repositories; retain all user-added repositories.
vm = root / "app/src/main/java/com/lagradost/cloudstream3/ui/settings/extensions/ExtensionsViewModel.kt"
data = vm.read_text(encoding="utf-8")
repos = """arrayOf(
            RepositoryData("BigBullApp", "https://repo.bigbullapp.com/repo.json"),
            RepositoryData("WioSpor", "https://raw.githubusercontent.com/Wiojelt/WioSpor/main/repo.json"),
            RepositoryData("MRC", "https://raw.githubusercontent.com/lepotane/MRC-builds/builds/repo.json"),
            RepositoryData("WioAnime", "https://raw.githubusercontent.com/Wiojelt/WioAnime/builds/repo.json"),
            RepositoryData("MegaWio", "https://raw.githubusercontent.com/Wiojelt/WioLand/builds/repo.json"),
            RepositoryData("TurkSinema", "https://raw.githubusercontent.com/Wiojelt/TurkSinema/main/repo.json"),
            RepositoryData("WioSinema", "https://raw.githubusercontent.com/Wiojelt/WioSinema/builds/repo.json")
        )"""
old1 = """val urls = (getKey<Array<RepositoryData>>(REPOSITORIES_KEY)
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
        ?: emptyArray()) + PREBUILT_REPOSITORIES + arrayOf(
        RepositoryData("BigBullApp", "https://repo.bigbullapp.com/repo.json"),
        RepositoryData("WioSpor", "https://raw.githubusercontent.com/Wiojelt/WioSpor/main/repo.json"),
        RepositoryData("MRC", "https://raw.githubusercontent.com/lepotane/MRC-builds/builds/repo.json")
        RepositoryData("WioAnime", "https://raw.githubusercontent.com/Wiojelt/WioAnime/builds/repo.json"),
        RepositoryData("MegaWio", "https://raw.githubusercontent.com/Wiojelt/WioLand/builds/repo.json"),
    )"""
new2 = """private fun repos() = (getKey<Array<RepositoryData>>(REPOSITORIES_KEY)
        ?: emptyArray()) + PREBUILT_REPOSITORIES + arrayOf(
        RepositoryData("BigBullApp", "https://repo.bigbullapp.com/repo.json"),
        RepositoryData("WioSpor", "https://raw.githubusercontent.com/Wiojelt/WioSpor/main/repo.json"),
        RepositoryData("MRC", "https://raw.githubusercontent.com/lepotane/MRC-builds/builds/repo.json"),
        RepositoryData("WioAnime", "https://raw.githubusercontent.com/Wiojelt/WioAnime/builds/repo.json"),
        RepositoryData("MegaWio", "https://raw.githubusercontent.com/Wiojelt/WioLand/builds/repo.json"),
        RepositoryData("TurkSinema", "https://raw.githubusercontent.com/Wiojelt/TurkSinema/main/repo.json"),
        RepositoryData("WioSinema", "https://raw.githubusercontent.com/Wiojelt/WioSinema/builds/repo.json")
    )"""
if data.count(old1) != 1 or data.count(old2) != 1:
    raise SystemExit("Repository integration anchor mismatch; source may have changed")
data = data.replace(old2, new2, 1)
vm.write_text(data, encoding="utf-8")
checks.append(str(vm.relative_to(root)))

print("Gezgin branding, black-gold theme, and repository integration applied:", ", ".join(checks))
