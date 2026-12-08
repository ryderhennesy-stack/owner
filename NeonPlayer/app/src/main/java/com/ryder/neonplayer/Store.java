package com.ryder.neonplayer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

public class Store {
    private static final String PREFS = "neon_player";
    private static final String KEY_FAVORITES = "favorites";
    private static final String KEY_SHUFFLE = "shuffle";
    private static final String KEY_REPEAT = "repeat";
    private static final String KEY_SPEED = "speed";
    private static final String KEY_LAST_TRACK = "last_track";
    private static final String KEY_LAST_POSITION = "last_position";

    private final SharedPreferences prefs;

    public Store(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean isFavorite(String key) {
        Set<String> set = prefs.getStringSet(KEY_FAVORITES, null);
        return set != null && set.contains(key);
    }

    public void toggleFavorite(String key) {
        Set<String> set = new HashSet<>(getFavorites());
        if (set.contains(key)) {
            set.remove(key);
        } else {
            set.add(key);
        }
        prefs.edit().putStringSet(KEY_FAVORITES, set).apply();
    }

    public Set<String> getFavorites() {
        Set<String> set = prefs.getStringSet(KEY_FAVORITES, null);
        return set == null ? new HashSet<String>() : set;
    }

    public boolean isShuffle() {
        return prefs.getBoolean(KEY_SHUFFLE, false);
    }

    public void setShuffle(boolean value) {
        prefs.edit().putBoolean(KEY_SHUFFLE, value).apply();
    }

    public int getRepeat() {
        return prefs.getInt(KEY_REPEAT, PlayerService.REPEAT_OFF);
    }

    public void setRepeat(int value) {
        prefs.edit().putInt(KEY_REPEAT, value).apply();
    }

    public float getSpeed() {
        return prefs.getFloat(KEY_SPEED, 1f);
    }

    public void setSpeed(float value) {
        prefs.edit().putFloat(KEY_SPEED, value).apply();
    }

    public String getLastTrackKey() {
        return prefs.getString(KEY_LAST_TRACK, null);
    }

    public void setLastTrack(String key, long position) {
        prefs.edit().putString(KEY_LAST_TRACK, key)
                .putLong(KEY_LAST_POSITION, position).apply();
    }
}
