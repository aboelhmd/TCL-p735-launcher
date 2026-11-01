package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Current temperature and sky for the home header, from Open-Meteo (no key, no account). One small
 * request at most every {@link #MAX_AGE_MS}, only when Home comes to the front, on a short-lived
 * thread; the last answer is kept in preferences so the header never waits on the network.
 * Where it is comes from config (weather_lat / weather_lon), so no location permission is needed.
 */
final class Weather {

    interface Listener {
        void onWeather(int temp, int icon, int label);
    }

    private static final long MAX_AGE_MS = 30 * 60 * 1000L;
    private static final String PREFS = "weather";

    private static boolean fetching;

    private Weather() {
    }

    /** Shows the cached reading now, then refreshes it if it is old. Call from the main thread. */
    static void load(Context context, Listener listener) {
        final Context app = context.getApplicationContext();
        String lat = app.getString(R.string.weather_lat).trim();
        String lon = app.getString(R.string.weather_lon).trim();
        if (lat.isEmpty() || lon.isEmpty()) return;
        final SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long at = prefs.getLong("at", 0);
        if (at != 0) deliver(prefs.getInt("temp", 0), prefs.getInt("code", 0), prefs.getInt("day", 1), listener);
        if (fetching || System.currentTimeMillis() - at < MAX_AGE_MS) return;
        fetching = true;
        final String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&current=temperature_2m,weather_code,is_day&timezone=auto";
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                StringBuilder body = new StringBuilder();
                try (BufferedReader in = new BufferedReader(
                        new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                    char[] buf = new char[1024];
                    int n;
                    while ((n = in.read(buf)) > 0 && body.length() < 8192) body.append(buf, 0, n);
                } finally {
                    c.disconnect();
                }
                JSONObject cur = new JSONObject(body.toString()).getJSONObject("current");
                final int temp = (int) Math.round(cur.getDouble("temperature_2m"));
                final int code = cur.getInt("weather_code");
                final int day = cur.optInt("is_day", 1);
                prefs.edit().putLong("at", System.currentTimeMillis()).putInt("temp", temp)
                        .putInt("code", code).putInt("day", day).apply();
                main.post(() -> deliver(temp, code, day, listener));
            } catch (Exception ignored) {
                // offline or the service is down: keep what is on screen
            } finally {
                fetching = false;
            }
        }, "weather").start();
    }

    private static void deliver(int temp, int code, int day, Listener listener) {
        int icon;
        int label;
        if (code == 0 || code == 1) {
            icon = day == 1 ? R.drawable.ic_weather_sun : R.drawable.ic_weather_moon;
            label = code == 0 ? R.string.weather_clear : R.string.weather_mostly_clear;
        } else if (code == 2 || code == 3) {
            icon = R.drawable.ic_weather_cloud;
            label = code == 2 ? R.string.weather_partly_cloudy : R.string.weather_cloudy;
        } else if (code == 45 || code == 48) {
            icon = R.drawable.ic_weather_cloud;
            label = R.string.weather_fog;
        } else if (code >= 71 && code <= 77 || code == 85 || code == 86) {
            icon = R.drawable.ic_weather_cloud;
            label = R.string.weather_snow;
        } else if (code >= 95) {
            icon = R.drawable.ic_weather_rain;
            label = R.string.weather_storm;
        } else {
            icon = R.drawable.ic_weather_rain;
            label = R.string.weather_rain;
        }
        listener.onWeather(temp, icon, label);
    }
}
