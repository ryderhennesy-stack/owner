package com.ryder.neonplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class NowPlayingActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Store store;
    private PlayerService service;
    private boolean bound;
    private boolean seekingFromUser;

    private TextView npTitle;
    private TextView npArtist;
    private TextView timeCurrent;
    private TextView timeTotal;
    private SeekBar seekBar;
    private ImageButton btnPlayPause;
    private ImageButton btnShuffle;
    private ImageButton btnRepeat;
    private ImageButton btnFav;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((PlayerService.LocalBinder) binder).getService();
            bound = true;
            refreshAll();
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
            updateProgress();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_now_playing);
        store = new Store(this);

        npTitle = findViewById(R.id.npTitle);
        npArtist = findViewById(R.id.npArtist);
        timeCurrent = findViewById(R.id.timeCurrent);
        timeTotal = findViewById(R.id.timeTotal);
        seekBar = findViewById(R.id.seekBar);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnShuffle = findViewById(R.id.btnShuffle);
        btnRepeat = findViewById(R.id.btnRepeat);
        btnFav = findViewById(R.id.btnFav);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        btnPlayPause.setOnClickListener(v -> {
            if (service != null) {
                service.toggle();
                refreshAll();
            }
        });

        findViewById(R.id.btnNext).setOnClickListener(v -> {
            if (service != null) {
                service.next(true);
                refreshAll();
            }
        });

        findViewById(R.id.btnPrev).setOnClickListener(v -> {
            if (service != null) {
                service.previous();
                refreshAll();
            }
        });

        btnShuffle.setOnClickListener(v -> {
            boolean value = !store.isShuffle();
            store.setShuffle(value);
            updateToggleStates();
        });

        btnRepeat.setOnClickListener(v -> {
            int mode = (store.getRepeat() + 1) % 3;
            store.setRepeat(mode);
            updateToggleStates();
        });

        btnFav.setOnClickListener(v -> {
            if (service != null && service.hasTrack()) {
                store.toggleFavorite(service.currentTrack().key());
                updateToggleStates();
            }
        });

        findViewById(R.id.btnSpeed).setOnClickListener(v -> showSpeedDialog());
        findViewById(R.id.btnSleep).setOnClickListener(v -> showSleepDialog());
        findViewById(R.id.btnEqualizer).setOnClickListener(v -> showEqualizerDialog());

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    timeCurrent.setText(TrackAdapter.formatTime(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                seekingFromUser = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                seekingFromUser = false;
                if (service != null) {
                    service.seekTo(seekBar.getProgress());
                }
            }
        });

        updateToggleStates();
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

    private void refreshAll() {
        if (service == null) {
            return;
        }
        Track track = service.currentTrack();
        if (track != null) {
            npTitle.setText(track.title);
            npArtist.setText(track.artist);
        }
        long duration = service.getDuration();
        if (duration <= 0 && track != null) {
            duration = track.duration;
        }
        seekBar.setMax((int) duration);
        timeTotal.setText(TrackAdapter.formatTime(duration));
        btnPlayPause.setImageResource(service.isPlaying()
                ? R.drawable.ic_pause : R.drawable.ic_play);
        updateToggleStates();
        updateProgress();
    }

    private void updateProgress() {
        if (service == null) {
            return;
        }
        if (!seekingFromUser) {
            long position = service.getPosition();
            seekBar.setProgress((int) position);
            timeCurrent.setText(TrackAdapter.formatTime(position));
        }
        btnPlayPause.setImageResource(service.isPlaying()
                ? R.drawable.ic_pause : R.drawable.ic_play);
        Track track = service.currentTrack();
        if (track != null && !track.title.equals(npTitle.getText().toString())) {
            refreshAll();
        }
    }

    private void updateToggleStates() {
        btnShuffle.setAlpha(store.isShuffle() ? 1f : 0.4f);
        int repeat = store.getRepeat();
        btnRepeat.setImageResource(repeat == PlayerService.REPEAT_ONE
                ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        btnRepeat.setAlpha(repeat == PlayerService.REPEAT_OFF ? 0.4f : 1f);
        if (service != null && service.hasTrack()) {
            boolean fav = store.isFavorite(service.currentTrack().key());
            btnFav.setImageResource(fav
                    ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
            btnFav.setAlpha(fav ? 1f : 0.6f);
        }
    }

    private void showSpeedDialog() {
        final float[] speeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
        String[] labels = new String[speeds.length];
        for (int i = 0; i < speeds.length; i++) {
            labels[i] = String.format(java.util.Locale.US, "%.2fx", speeds[i]);
        }
        int checked = 2;
        float current = store.getSpeed();
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - current) < 0.01f) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.speed)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    if (service != null) {
                        service.setSpeed(speeds[which]);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showSleepDialog() {
        final long[] options = {-1, 15 * 60_000L, 30 * 60_000L, 60 * 60_000L};
        String[] labels = {
                getString(R.string.sleep_off), "15 мин", "30 мин", "60 мин"};
        int checked = service != null && service.isSleepTimerSet() ? 1 : 0;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.sleep_timer)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    if (service != null) {
                        service.setSleepTimer(options[which] < 0 ? 0 : options[which]);
                        Toast.makeText(this,
                                options[which] < 0 ? getString(R.string.sleep_off)
                                        : getString(R.string.sleep_set, labels[which]),
                                Toast.LENGTH_SHORT).show();
                    }
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showEqualizerDialog() {
        if (service == null) {
            return;
        }
        android.media.audiofx.Equalizer equalizer = service.getEqualizer();
        if (equalizer == null) {
            Toast.makeText(this, R.string.off, Toast.LENGTH_SHORT).show();
            return;
        }
        android.media.audiofx.BassBoost bass = service.getBassBoost();
        short bandCount = equalizer.getNumberOfBands();
        short[] range = equalizer.getBandLevelRange();

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);

        for (short band = 0; band < bandCount; band++) {
            final short b = band;
            int center = equalizer.getCenterFreq(band) / 1000;
            String label = center >= 1000
                    ? String.format(java.util.Locale.US, "%.1f кГц", center / 1000f)
                    : String.format(java.util.Locale.US, "%d Гц", center);

            TextView text = new TextView(this);
            text.setText(label);
            text.setTextColor(getResources().getColor(R.color.text_secondary));
            layout.addView(text);

            SeekBar bar = new SeekBar(this);
            bar.setMax(range[1] - range[0]);
            bar.setProgress(equalizer.getBandLevel(band) - range[0]);
            bar.setProgressTintList(
                    android.content.res.ColorStateList.valueOf(0xFFB84DFF));
            bar.setThumbTintList(
                    android.content.res.ColorStateList.valueOf(0xFFFF4D9E));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress,
                                              boolean fromUser) {
                    if (fromUser) {
                        equalizer.setBandLevel(b, (short) (progress + range[0]));
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
            layout.addView(bar);
        }

        if (bass != null) {
            TextView bassLabel = new TextView(this);
            bassLabel.setText("Bass Boost");
            bassLabel.setTextColor(getResources().getColor(R.color.text_secondary));
            layout.addView(bassLabel);

            SeekBar bassBar = new SeekBar(this);
            bassBar.setMax(1000);
            bassBar.setProgress(bass.getRoundedStrength());
            bassBar.setProgressTintList(
                    android.content.res.ColorStateList.valueOf(0xFFB84DFF));
            bassBar.setThumbTintList(
                    android.content.res.ColorStateList.valueOf(0xFFFF4D9E));
            bassBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress,
                                              boolean fromUser) {
                    if (fromUser) {
                        bass.setStrength((short) progress);
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
            layout.addView(bassBar);
        }

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.equalizer)
                .setView(layout)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
