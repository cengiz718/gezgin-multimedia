from pathlib import Path

root = Path("fermatax")
fragment = root / "fermata/src/main/java/me/aap/fermata/ui/fragment/FoldersFragment.java"
source = fragment.read_text(encoding="utf-8")

def once(old, new, label):
    global source
    if old not in source:
        raise SystemExit("Gezgin overlay patch failed: missing " + label)
    source = source.replace(old, new, 1)

once("import android.view.View;\n",
     "import android.view.View;\n\nimport me.aap.fermata.addon.catalog.RemoteCatalogDialog;\nimport me.aap.fermata.addon.catalog.DrivingDashboardDialog;\nimport me.aap.fermata.addon.catalog.PrayerTimesDialog;\nimport me.aap.fermata.addon.catalog.DailyInfoDialog;\nimport me.aap.fermata.addon.catalog.QiblaCompassDialog;\nimport me.aap.fermata.addon.catalog.ReligiousLibraryDialog;\nimport me.aap.fermata.addon.catalog.TurkishTvSourcesDialog;\n",
     "View import")

once("if (itemId == R.id.folders_add) {\n\t\t\taddFolder();",
     "if (itemId == R.id.gezgin_remote_catalog) {\n\t\t\tRemoteCatalogDialog.show(getContext(), getMainActivity());\n\t\t\treturn true;\n\t\t}\n\t\tif (itemId == R.id.folders_add) {\n\t\t\taddFolder();",
     "navbar handler")

once("b.addItem(R.id.m3u_playlist, R.string.m3u_playlist);",
     "b.addItem(R.id.m3u_playlist, R.string.m3u_playlist);\n\t\t\tb.addItem(R.id.gezgin_turkish_tv_sources, \"Türkçe TV / EPG Kaynakları\");\n\t\t\tb.addItem(R.id.gezgin_remote_catalog, R.string.gezgin_add_catalog);\n\t\t\tb.addItem(R.id.gezgin_driving_dashboard, \"Dijital Hız Kadranı\");\n\t\t\tb.addItem(R.id.gezgin_prayer_times, \"Namaz Vakitleri / İmsakiye\");\n\t\t\tb.addItem(R.id.gezgin_daily_info, \"Hava Durumu / Döviz / Hicrî Takvim\");\n\t\t\tb.addItem(R.id.gezgin_qibla, \"Kıble Pusulası\");\n\t\t\tb.addItem(R.id.gezgin_religious_library, \"Dini İçerik Kütüphanesi\");",
     "add-folder menu")

once("if (itemId == R.id.vfs_file_system) {\n\t\t\taddFolderPicker();",
     "if (itemId == R.id.gezgin_turkish_tv_sources) {\n\t\t\tTurkishTvSourcesDialog.show(getContext());\n\t\t\treturn true;\n\t\t} else if (itemId == R.id.gezgin_remote_catalog) {\n\t\t\tRemoteCatalogDialog.show(getContext(), getMainActivity());\n\t\t\treturn true;\n\t\t} else if (itemId == R.id.gezgin_driving_dashboard) {\n\t\t\tDrivingDashboardDialog.show(getContext());\n\t\t\treturn true;\n\t\t} else if (itemId == R.id.gezgin_prayer_times) {\n\t\t\tPrayerTimesDialog.show(getContext());\n\t\t\treturn true;\n\t\t} else if (itemId == R.id.gezgin_daily_info) {\n\t\t\tDailyInfoDialog.show(getContext());\n\t\t\treturn true;\n\t\t} else if (itemId == R.id.gezgin_qibla) {\n\t\t\tQiblaCompassDialog.show(getContext());\n\t\t\treturn true;\n\t\t} else if (itemId == R.id.gezgin_religious_library) {\n\t\t\tReligiousLibraryDialog.show(getContext());\n\t\t\treturn true;\n\t\t} else if (itemId == R.id.vfs_file_system) {\n\t\t\taddFolderPicker();",
     "add-folder action handler")

fragment.write_text(source, encoding="utf-8")
