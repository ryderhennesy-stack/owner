package com.ryder.neonplayer;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class MainActivity extends Activity implements TrackAdapter.Listener {

    private static final int REQUEST_PERMISSIONS = 1;

    private static final int SORT_TITLE = 0;
    private static final int SORT_ARTIST = 1;
    private static final int SORT_DURATION = 2;
    private static final int SORT_DATE = 3;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private Store store;
    private TrackAdapter adapter;
    private List<Track> allTracks = new ArrayList<>();
    private List<Track> visibleTracks = new ArrayList<>();
    private boolean showFavoritesOnly;
    private int sortMode = SORT_TITLE;
    private String query = "";

    private PlayerService service;
    private boolean bound;

    private ListView listView;
    private TextView emptyView;
    private TextView titleBar;
    private View miniPlayer;
    private TextView miniTitle;
    private TextView miniArtist;
    private ImageButton btnMiniPlay;
    private EditText searchBox;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((PlayerService.LocalBinder) binder).getService();
            bound = true;
            updateMiniPlayer();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
            bound = false;
        }
    };

    private final Runnable uiUpdater = new Runnable() {
        @Override
        public void run() {
            updateMiniPlayer();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        store = new Store(this);

        listView = findViewById(R.id.trackList);
        emptyView = findViewById(R.id.emptyView);
        titleBar = findViewById(R.id.titleBar);
        miniPlayer = findViewById(R.id.miniPlayer);
        miniTitle = findViewById(R.id.miniTitle);
        miniArtist = findViewById(R.id.miniArtist);
        btnMiniPlay = findViewById(R.id.btnMiniPlay);
        searchBox = findViewById(R.id.searchBox);
        ImageButton btnShuffleAll = findViewById(R.id.btnShuffleAll);
        ImageButton btnFavorites = findViewById(R.id.btnFavorites);
        ImageButton btnSort = findViewById(R.id.btnSort);

        adapter = new TrackAdapter(this, store, visibleTracks, this);
        listView.setAdapter(adapter);
        listView.setEmptyView(emptyView);

        searchBox.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                query = s.toString().trim().toLowerCase();
                applyFilterAndSort();
            }
        });

        btnShuffleAll.setOnClickListener(v -> {
            if (!visibleTracks.isEmpty()) {
                store.setShuffle(true);
                playList(0);
                Toast.makeText(this, R.string.menu_shuffle_all, Toast.LENGTH_SHORT).show();
            }
        });

        btnFavorites.setOnClickListener(v -> {
            showFavoritesOnly = !showFavoritesOnly;
            titleBar.setText(showFavoritesOnly ? R.string.favorites : R.string.all_songs);
            btnFavorites.setImageResource(showFavoritesOnly
                    ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
            applyFilterAndSort();
        });

        btnSort.setOnClickListener(v -> showSortMenu(v));

        btnMiniPlay.setOnClickListener(v -> {
            if (service != null) {
                service.toggle();
                updateMiniPlayer();
            }
        });

        findViewById(R.id.btnMiniNext).setOnClickListener(v -> {
            if (service != null) {
                service.next(true);
                updateMiniPlayer();
            }
        });

        miniPlayer.setOnClickListener(v ->
                startActivity(new Intent(this, NowPlayingActivity.class)));

        if (hasAudioPermission()) {
            loadTracks();
        } else {
            requestPermissions();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        bindService(new Intent(this, PlayerService.class), connection,
                Context.BIND_AUTO_CREATE);
        bound = true;
        handler.post(uiUpdater);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (bound) {
            unbindService(connection);
            bound = false;
        }
        handler.removeCallbacks(uiUpdater);
    }

    @Override
    public void onTrackClick(int position) {
        playList(position);
    }

    @Override
    public void onFavoriteClick(int position) {
        Track track = visibleTracks.get(position);
        if (showFavoritesOnly && store.isFavorite(track.key())) {
            Toast.makeText(this, R.string.remove_favorite, Toast.LENGTH_SHORT).show();
        }
        store.toggleFavorite(track.key());
        adapter.notifyDataSetChanged();
    }

    private void playList(int position) {
        Intent intent = new Intent(this, PlayerService.class);
        intent.setAction(PlayerService.ACTION_PLAY_LIST);
        intent.putExtra(PlayerService.EXTRA_INDEX, position);
        intent.putParcelableArrayListExtra(PlayerService.EXTRA_QUEUE,
                new ArrayList<>(visibleTracks));
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        startActivity(new Intent(this, NowPlayingActivity.class));
    }

    private void updateMiniPlayer() {
        if (service != null && service.hasTrack()) {
            Track track = service.currentTrack();
            miniTitle.setText(track.title);
            miniArtist.setText(track.artist);
            btnMiniPlay.setImageResource(service.isPlaying()
                    ? R.drawable.ic_pause : R.drawable.ic_play);
            miniPlayer.setVisibility(View.VISIBLE);
        } else {
            miniPlayer.setVisibility(View.GONE);
        }
    }

    private void showSortMenu(View anchor) {
        android.widget.PopupMenu popup = new android.widget.PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_main, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_refresh) {
                loadTracks();
                return true;
            }
            if (id == R.id.sort_title) {
                sortMode = SORT_TITLE;
            } else if (id == R.id.sort_artist) {
                sortMode = SORT_ARTIST;
            } else if (id == R.id.sort_duration) {
                sortMode = SORT_DURATION;
            } else if (id == R.id.sort_date) {
                sortMode = SORT_DATE;
            }
            applyFilterAndSort();
            return true;
        });
        popup.show();
    }

    private boolean hasAudioPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_MEDIA_AUDIO,
                    Manifest.permission.POST_NOTIFICATIONS}, REQUEST_PERMISSIONS);
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE}, REQUEST_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_PERMISSIONS) {
            return;
        }
        for (int result : grantResults) {
            if (result == PackageManager.PERMISSION_GRANTED) {
                loadTracks();
                return;
            }
        }
        emptyView.setVisibility(View.VISIBLE);
        emptyView.setText(R.string.grant_access);
        emptyView.setOnClickListener(v -> {
            if (!hasAudioPermission()) {
                requestPermissions();
            } else {
                loadTracks();
            }
        });
    }

    private void loadTracks() {
        emptyView.setVisibility(View.GONE);
        new AsyncTask<Void, Void, List<Track>>() {
            @Override
            protected List<Track> doInBackground(Void... voids) {
                return queryTracks();
            }

            @Override
            protected void onPostExecute(List<Track> tracks) {
                allTracks = tracks;
                applyFilterAndSort();
            }
        }.execute();
    }

    private List<Track> queryTracks() {
        List<Track> result = new ArrayList<>();
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.DATE_ADDED
        };
        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0";
        try (Cursor cursor = getContentResolver().query(collection, projection,
                selection, null, null)) {
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    long duration = cursor.getLong(4);
                    if (duration < 30000) {
                        continue;
                    }
                    String title = cursor.getString(1);
                    String artist = cursor.getString(2);
                    String album = cursor.getString(3);
                    String path = cursor.getString(5);
                    result.add(new Track(cursor.getLong(0),
                            title == null ? "Unknown" : title,
                            artist == null || artist.isEmpty()
                                    ? getString(R.string.unknown_artist) : artist,
                            album == null ? "" : album,
                            duration, path, cursor.getLong(6)));
                }
            }
        } catch (SecurityException ignored) {
        }
        return result;
    }

    private void applyFilterAndSort() {
        visibleTracks.clear();
        List<Track> source = showFavoritesOnly
                ? filterFavorites(allTracks) : allTracks;
        for (Track track : source) {
            if (query.isEmpty()
                    || track.title.toLowerCase().contains(query)
                    || track.artist.toLowerCase().contains(query)
                    || track.album.toLowerCase().contains(query)) {
                visibleTracks.add(track);
            }
        }
        Comparator<Track> comparator;
        switch (sortMode) {
            case SORT_ARTIST:
                comparator = (a, b) -> a.artist.compareToIgnoreCase(b.artist);
                break;
            case SORT_DURATION:
                comparator = (a, b) -> Long.compare(b.duration, a.duration);
                break;
            case SORT_DATE:
                comparator = (a, b) -> Long.compare(b.dateAdded, a.dateAdded);
                break;
            default:
                comparator = (a, b) -> a.title.compareToIgnoreCase(b.title);
                break;
        }
        Collections.sort(visibleTracks, comparator);
        adapter.setTracks(visibleTracks);
        emptyView.setVisibility(visibleTracks.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private List<Track> filterFavorites(List<Track> tracks) {
        List<Track> result = new ArrayList<>();
        java.util.Set<String> favorites = store.getFavorites();
        for (Track track : tracks) {
            if (favorites.contains(track.key())) {
                result.add(track);
            }
        }
        return result;
    }
}
