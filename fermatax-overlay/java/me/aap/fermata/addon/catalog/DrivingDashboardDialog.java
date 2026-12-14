package me.aap.fermata.addon.catalog;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;

import java.util.Locale;

/** GPS speedometer. GPS permission is requested only when the user starts it. */
public final class DrivingDashboardDialog {
    private DrivingDashboardDialog() { }

    public static void show(Context context) {
        if (!(context instanceof Activity)) {
            Toast.makeText(context, "Sürüş paneli bu ekrandan açılamadı.", Toast.LENGTH_LONG).show();
            return;
        }
        Activity activity = (Activity) context;
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(24, 28, 24, 24);
        root.setBackgroundColor(Color.rgb(15, 15, 17));
        TextView speed = new TextView(context);
        speed.setText("0");
        speed.setTextColor(Color.rgb(220, 180, 75));
        speed.setTextSize(72);
        speed.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        speed.setGravity(Gravity.CENTER);
        TextView unit = new TextView(context);
        unit.setText("km/sa · GPS bekleniyor");
        unit.setTextColor(Color.LTGRAY);
        unit.setTextSize(17);
        unit.setGravity(Gravity.CENTER);
        Button start = new Button(context);
        start.setText("HIZ ÖLÇÜMÜNÜ BAŞLAT");
        Button stop = new Button(context);
        stop.setText("DURDUR");
        root.addView(speed, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(unit);
        root.addView(start);
        root.addView(stop);
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle("Gezgin · Dijital Hız Kadranı")
                .setView(root).setNegativeButton("Kapat", null).create();
        final LocationManager manager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        final LocationListener[] active = new LocationListener[1];
        Runnable cleanup = () -> {
            if (active[0] != null) {
                try { manager.removeUpdates(active[0]); } catch (SecurityException ignored) { }
                active[0] = null;
            }
        };
        start.setOnClickListener(v -> {
            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                    && ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 7314);
                unit.setText("Konum izni verin ve Başlat'a tekrar dokunun.");
                return;
            }
            cleanup.run();
            LocationListener listener = new LocationListener() {
                @Override public void onLocationChanged(Location location) {
                    float kmh = location.hasSpeed() ? location.getSpeed() * 3.6f : 0f;
                    speed.setText(String.format(Locale.getDefault(), "%.0f", kmh));
                    unit.setText("km/sa · GPS doğruluğu: " + Math.round(location.getAccuracy()) + " m");
                }
                @Override public void onProviderEnabled(String provider) { }
                @Override public void onProviderDisabled(String provider) { unit.setText("GPS kapalı. Konum hizmetini açın."); }
                @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
            };
            active[0] = listener;
            try {
                boolean requested = false;
                for (String provider : manager.getProviders(true)) {
                    if (LocationManager.GPS_PROVIDER.equals(provider) || LocationManager.NETWORK_PROVIDER.equals(provider)) {
                        manager.requestLocationUpdates(provider, 1000L, 0f, listener);
                        requested = true;
                    }
                }
                if (!requested) unit.setText("Konum sağlayıcısı bulunamadı.");
                else unit.setText("GPS konumu bekleniyor…");
            } catch (SecurityException ex) {
                unit.setText("Konum izni gerekli.");
            }
        });
        stop.setOnClickListener(v -> {
            cleanup.run();
            speed.setText("0");
            unit.setText("Ölçüm durduruldu.");
        });
        dialog.setOnDismissListener(d -> cleanup.run());
        dialog.show();
    }
}
