from pathlib import Path

root = Path("fermatax")
fragment = root / "fermata/src/main/java/me/aap/fermata/ui/fragment/FoldersFragment.java"
source = fragment.read_text(encoding="utf-8")

def once(old, new, label):
    global source
    if old not in source:
        raise SystemExit("Gezgin overlay patch failed: missing " + label)
    source = source.replace(old, new, 1)

once("import android.view.View;\n", "import android.view.View;\n\nimport me.aap.fermata.addon.catalog.RemoteCatalogDialog;\nimport me.aap.fermata.addon.catalog.DrivingDashboardDialog;\nimport me.aap.fermata.addon.catalog.PrayerTimesDialog;\n", "View import")
once("if (itemId == R.id.gezgin_driving_dashboard) {
			DrivingDashboardDialog.show(getContext());
			return true;
		}
		if (itemId == R.id.gezgin_prayer_times) {
			PrayerTimesDialog.show(getContext());
			return true;
		}
		if (itemId == R.id.folders_add) {
			addFolder();",
     "if (itemId == R.id.gezgin_remote_catalog) {\n\t\t\tRemoteCatalogDialog.show(getContext());\n\t\t\treturn true;\n\t\t}\n\t\tif (itemId == R.id.folders_add) {\n\t\t\taddFolder();",
     "navbar handler")
once("b.addItem(R.id.m3u_playlist, R.string.m3u_playlist);
			b.addItem(R.id.gezgin_driving_dashboard, "Dijital Hız Kadranı");
			b.addItem(R.id.gezgin_prayer_times, "Namaz Vakitleri / İmsakiye");",
     "b.addItem(R.id.m3u_playlist, R.string.m3u_playlist);\n\t\t\tb.addItem(R.id.gezgin_remote_catalog, R.string.gezgin_add_catalog);",
     "add-folder menu")
fragment.write_text(source, encoding="utf-8")
