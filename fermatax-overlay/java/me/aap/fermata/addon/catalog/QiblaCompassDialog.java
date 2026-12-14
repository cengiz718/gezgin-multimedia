package me.aap.fermata.addon.catalog;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;

import java.util.Locale;

/** Live Qibla bearing and compass using device sensors and current location. */
public final class QiblaCompassDialog {
    private static final double KAABA_LAT = 21.422487;
    private static final double KAABA_LON = 39.826206;
    private QiblaCompassDialog() { }

    public static void show(Context context) {
        if (!(context instanceof Activity)) {
            Toast.makeText(context, "Kıble pusulası bu ekrandan açılamadı.", Toast.LENGTH_LONG).show();
            return;
        }
        Activity activity = (Activity) context;
        SensorManager sensors = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        LocationManager locations = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        Sensor rotation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(24, 28, 24, 24);
        TextView arrow = new TextView(context);
        arrow.setText("↑");
        arrow.setTextSize(104);
        arrow.setGravity(Gravity.CENTER);
        TextView direction = new TextView(context);
        direction.setText("Konum bekleniyor…");
        direction.setTextSize(18);
        direction.setGravity(Gravity.CENTER);
        TextView instruction = new TextView(context);
        instruction.setText("Pusulayı kalibre etmek için telefonu sekiz çizerek hareket ettirin.");
        instruction.setGravity(Gravity.CENTER);
        panel.addView(arrow);
        panel.addView(direction);
        panel.addView(instruction);

        AlertDialog dialog = new AlertDialog.Builder(context).setTitle("Gezgin · Kıble Pusulası")
                .setView(panel).setNegativeButton("Kapat", null).create();

        final double[] qibla = {Double.NaN};
        final float[] azimuth = {0f};
        final float[] rotationMatrix = new float[9];
        final float[] orientation = new float[3];
        SensorEventListener sensorListener = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent event) {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
                SensorManager.getOrientation(rotationMatrix, orientation);
                azimuth[0] = (float) Math.toDegrees(orientation[0]);
                update();
            }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
            private void update() {
                if (Double.isNaN(qibla[0])) return;
                double relative = normalize(qibla[0] - azimuth[0]);
                arrow.setRotation((float) relative);
                direction.setText(String.format(Locale.getDefault(),
                        "Kâbe yönü: %.0f°\nTelefonu %s çevirin.",
                        qibla[0], relative < 180 ? "sağa" : "sola"));
            }
        };
        LocationListener locationListener = new LocationListener() {
            @Override public void onLocationChanged(Location location) {
                qibla[0] = bearing(location.getLatitude(), location.getLongitude(), KAABA_LAT, KAABA_LON);
                direction.setText(String.format(Locale.getDefault(), "Kıble açısı: %.0f° · Pusula ölçülüyor…", qibla[0]));
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { direction.setText("Konum servisini açın."); }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };

        dialog.setOnDismissListener(d -> {
            sensors.unregisterListener(sensorListener);
            try { locations.removeUpdates(locationListener); } catch (SecurityException ignored) { }
        });
        dialog.setOnShowListener(d -> {
            if (rotation == null) {
                direction.setText("Bu cihazda uygun pusula sensörü bulunamadı.");
                return;
            }
            sensors.registerListener(sensorListener, rotation, SensorManager.SENSOR_DELAY_UI);
            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                    && ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 7315);
                direction.setText("Kıble yönünü hesaplamak için konum izni verin, sonra yeniden açın.");
                return;
            }
            try {
                Location last = null;
                for (String provider : locations.getProviders(true)) {
                    if (LocationManager.GPS_PROVIDER.equals(provider) || LocationManager.NETWORK_PROVIDER.equals(provider)) {
                        Location candidate = locations.getLastKnownLocation(provider);
                        if (candidate != null && (last == null || candidate.getTime() > last.getTime())) last = candidate;
                        locations.requestLocationUpdates(provider, 3000L, 10f, locationListener);
                    }
                }
                if (last != null) locationListener.onLocationChanged(last);
                else direction.setText("Konum alınıyor… Açık alanda bekleyin.");
            } catch (SecurityException ex) {
                direction.setText("Konum izni gerekli.");
            }
        });
        dialog.show();
    }

    private static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dLon = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dLon) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dLon);
        return normalize(Math.toDegrees(Math.atan2(y, x)));
    }

    private static double normalize(double angle) {
        return (angle % 360 + 360) % 360;
    }
}
