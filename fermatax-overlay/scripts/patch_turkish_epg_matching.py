from pathlib import Path

root = Path("fermatax")
matcher = root / "modules/tv/src/main/java/me/aap/fermata/addon/tv/m3u/XmlTvChannelMatcher.java"
source = matcher.read_text(encoding="utf-8")

old = """\t\t\t\tif (Character.getType(value) != NON_SPACING_MARK) {
\t\t\t\t\tbuilder.append(Character.toLowerCase(value));
\t\t\t\t}"""
new = """\t\t\t\tif (Character.getType(value) != NON_SPACING_MARK) {
\t\t\t\t\t// Turkish dotless i and dotted I must compare consistently in EPG names.
\t\t\t\t\tbuilder.append((value == '\\u0131') ? 'i' : Character.toLowerCase(value));
\t\t\t\t}"""
if new not in source:
    if old not in source:
        raise SystemExit("Turkish EPG patch failed: normalizeName implementation changed")
    source = source.replace(old, new, 1)
    matcher.write_text(source, encoding="utf-8")

test = root / "modules/tv/src/test/java/me/aap/fermata/addon/tv/m3u/XmlTvCharacterizationTest.java"
test_source = test.read_text(encoding="utf-8")
old_test = """\t\tassertEquals("cafe tv", XmlTvChannelMatcher.normalizeName("Café TV"));
\t}"""
new_test = """\t\tassertEquals("cafe tv", XmlTvChannelMatcher.normalizeName("Café TV"));
\t\tassertEquals(XmlTvChannelMatcher.normalizeName("IĞDIR TV"),
\t\t\t\tXmlTvChannelMatcher.normalizeName("ığdır tv"));
\t\tassertEquals(XmlTvChannelMatcher.normalizeName("İSTANBUL TV"),
\t\t\t\tXmlTvChannelMatcher.normalizeName("istanbul tv"));
\t}"""
if new_test not in test_source:
    if old_test not in test_source:
        raise SystemExit("Turkish EPG test patch failed: expected test location not found")
    test_source = test_source.replace(old_test, new_test, 1)
    test.write_text(test_source, encoding="utf-8")

print("Turkish XMLTV channel-name normalization patch applied.")
