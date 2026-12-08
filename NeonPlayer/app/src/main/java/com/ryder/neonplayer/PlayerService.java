package com.ryder.neonplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class PlayerService extends Service {

    public static final String ACTION_PLAY_LIST = "com.ryder.neonplayer.ACTION_PLAY_LIST";
    public static final String ACTION_TOGGLE = "com.ryder.neonplayer.ACTION_TOGGLE";
    public static final String ACTION_NEXT = "com.ryder.neonplayer.ACTION_NEXT";
    public static final String ACTION_PREV = "com.ryder.neonplayer.ACTION_PREV";
    public static final String ACTION_CLOSE = "com.ryder.neonplayer.ACTION_CLOSE";
    public static final String EXTRA_INDEX = "index";
    public static final String EXTRA_QUEUE = "queue";

    public static final int REPEAT_OFF = 0;
    public static final int REPEAT_ALL = 1;
    public static final int REPEAT_ONE = 2;

    private static final String CHANNEL_ID = "playback";
    private static final int NOTIFICATION_ID = 42;

    public class LocalBinder extends Binder {
        public PlayerService getService() {
            return PlayerService.this;
        }
    }

    private final LocalBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private MediaPlayer player;
    private MediaSession session;
    private Equalizer equalizer;
    private BassBoost bassBoost;
    private Store store;

    private List<Track> queue = new ArrayList<>();
    private int index = -1;
    private boolean prepared;
    private boolean startedAsForeground;
    private Runnable sleepRunnable;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (ACTION_TOGGLE.equals(action)) {
                toggle();
            } else if (ACTION_NEXT.equals(action)) {
                next(true);
            } else if (ACTION_PREV.equals(action)) {
                previous();
            } else if (ACTION_CLOSE.equals(action)) {
                shutdown();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        store = new Store(this);
        session = new MediaSession(this, "NeonPlayer");
        session.setCallback(new SessionCallback());
        session.setSessionActivity(PendingIntent.getActivity(this, 0,
                new Intent(this, NowPlayingActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        session.setActive(true);

        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_TOGGLE);
        filter.addAction(ACTION_NEXT);
        filter.addAction(ACTION_PREV);
        filter.addAction(ACTION_CLOSE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, filter);
        }

        player = new MediaPlayer();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
        player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        player.setOnPreparedListener(mp -> {
            prepared = true;
            mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(store.getSpeed()));
            mp.start();
            updateSession();
            updateNotification();
            saveState();
        });
        player.setOnCompletionListener(mp -> onTrackEnded());
        player.setOnErrorListener((mp, what, extra) -> {
            prepared = false;
            next(true);
            return true;
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_PLAY_LIST.equals(intent.getAction())) {
            ArrayList<Track> list = intent.getParcelableArrayListExtra(EXTRA_QUEUE);
            int idx = intent.getIntExtra(EXTRA_INDEX, 0);
            if (list != null && !list.isEmpty()) {
                queue = list;
                playAt(idx);
            }
        } else {
            if (!startedAsForeground) {
                startForegroundCompat();
            }
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try {
            unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
        }
        releaseEffects();
        if (player != null) {
            player.release();
            player = null;
        }
        if (session != null) {
            session.release();
            session = null;
        }
        super.onDestroy();
    }

    private void playAt(int idx) {
        if (idx < 0 || idx >= queue.size()) {
            return;
        }
        index = idx;
        prepared = false;
        player.reset();
        Track track = queue.get(index);
        try {
            player.setDataSource(this, ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, track.id));
            player.prepareAsync();
        } catch (Exception e) {
            next(true);
            return;
        }
        if (!startedAsForeground) {
            startForegroundCompat();
        } else {
            updateSession();
            updateNotification();
        }
    }

    private void onTrackEnded() {
        prepared = false;
        int repeat = store.getRepeat();
        if (repeat == REPEAT_ONE) {
            playAt(index);
        } else if (store.isShuffle()) {
            if (queue.size() > 1) {
                int nextIndex;
                do {
                    nextIndex = random.nextInt(queue.size());
                } while (nextIndex == index);
                playAt(nextIndex);
            } else {
                playAt(0);
            }
        } else if (index + 1 < queue.size()) {
            playAt(index + 1);
        } else if (repeat == REPEAT_ALL) {
            playAt(0);
        } else {
            updateSession();
            updateNotification();
            stopForeground(false);
        }
    }

    public void toggle() {
        if (index < 0 || index >= queue.size()) {
            return;
        }
        if (!prepared) {
            return;
        }
        if (player.isPlaying()) {
            player.pause();
        } else {
            player.start();
        }
        updateSession();
        updateNotification();
        saveState();
    }

    public void next(boolean userAction) {
        if (queue.isEmpty()) {
            return;
        }
        int nextIndex = index + 1;
        if (nextIndex >= queue.size()) {
            if (!userAction && store.getRepeat() == REPEAT_OFF) {
                return;
            }
            nextIndex = 0;
        }
        playAt(nextIndex);
    }

    public void previous() {
        if (queue.isEmpty()) {
            return;
        }
        if (prepared && player.getCurrentPosition() > 3000) {
            player.seekTo(0);
            updateSession();
            return;
        }
        int prevIndex = index - 1;
        if (prevIndex < 0) {
            prevIndex = queue.size() - 1;
        }
        playAt(prevIndex);
    }

    public void seekTo(long position) {
        if (prepared) {
            player.seekTo((int) position);
            updateSession();
        }
    }

    public void setSpeed(float speed) {
        store.setSpeed(speed);
        if (prepared) {
            player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
            updateSession();
        }
    }

    public boolean isPlaying() {
        return prepared && player.isPlaying();
    }

    public boolean hasTrack() {
        return index >= 0 && index < queue.size();
    }

    public Track currentTrack() {
        return hasTrack() ? queue.get(index) : null;
    }

    public long getPosition() {
        try {
            return prepared ? player.getCurrentPosition() : 0;
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public long getDuration() {
        try {
            return prepared ? player.getDuration() : 0;
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public void setSleepTimer(long millis) {
        handler.removeCallbacks(sleepRunnable);
        sleepRunnable = null;
        if (millis <= 0) {
            return;
        }
        sleepRunnable = () -> {
            if (prepared && player.isPlaying()) {
                player.pause();
                updateSession();
                updateNotification();
            }
            sleepRunnable = null;
        };
        handler.postDelayed(sleepRunnable, millis);
    }

    public boolean isSleepTimerSet() {
        return sleepRunnable != null;
    }

    public int getAudioSessionId() {
        return player.getAudioSessionId();
    }

    public Equalizer getEqualizer() {
        if (equalizer == null) {
            try {
                equalizer = new Equalizer(0, getAudioSessionId());
                bassBoost = new BassBoost(0, getAudioSessionId());
                equalizer.setEnabled(true);
                bassBoost.setEnabled(true);
            } catch (Exception e) {
                releaseEffects();
            }
        }
        return equalizer;
    }

    public BassBoost getBassBoost() {
        getEqualizer();
        return bassBoost;
    }

    private void releaseEffects() {
        if (equalizer != null) {
            equalizer.release();
            equalizer = null;
        }
        if (bassBoost != null) {
            bassBoost.release();
            bassBoost = null;
        }
    }

    private void saveState() {
        Track track = currentTrack();
        if (track != null) {
            store.setLastTrack(track.key(), player.getCurrentPosition());
        }
    }

    private void startForegroundCompat() {
        startForeground(NOTIFICATION_ID, buildNotification());
        startedAsForeground = true;
    }

    private void updateSession() {
        if (session == null) {
            return;
        }
        Track track = currentTrack();
        boolean playing = isPlaying();
        long actions = PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(playing ? PlaybackState.STATE_PLAYING
                                : PlaybackState.STATE_PAUSED,
                        getPosition(), playing ? store.getSpeed() : 0f)
                .build());
        if (track != null) {
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, track.duration)
                    .build());
        }
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIFICATION_ID, buildNotification());
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    getString(R.string.notification_channel),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }

        Track track = currentTrack();
        boolean playing = isPlaying();

        PendingIntent toggleIntent = PendingIntent.getBroadcast(this, 1,
                new Intent(ACTION_TOGGLE),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent nextIntent = PendingIntent.getBroadcast(this, 2,
                new Intent(ACTION_NEXT),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent prevIntent = PendingIntent.getBroadcast(this, 3,
                new Intent(ACTION_PREV),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent closeIntent = PendingIntent.getBroadcast(this, 4,
                new Intent(ACTION_CLOSE),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = track != null ? track.title : getString(R.string.app_name);
        String text = track != null ? track.artist : getString(R.string.unknown_artist);

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.ic_music)
                .setContentTitle(title)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(playing)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setContentIntent(PendingIntent.getActivity(this, 5,
                        new Intent(this, NowPlayingActivity.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        applyLiveUpdates(builder, playing);
        builder
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, R.drawable.ic_prev),
                        getString(R.string.prev), prevIntent).build())
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this,
                                playing ? R.drawable.ic_pause : R.drawable.ic_play),
                        getString(playing ? R.string.pause : R.string.play),
                        toggleIntent).build())
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, R.drawable.ic_next),
                        getString(R.string.next), nextIntent).build())
                .setDeleteIntent(closeIntent);
        return builder.build();
    }

    private void applyLiveUpdates(Notification.Builder builder, boolean playing) {
        if (Build.VERSION.SDK_INT < 36) {
            return;
        }
        Track track = currentTrack();
        if (track == null) {
            return;
        }
        long duration = getDuration() > 0 ? getDuration() : track.duration;
        if (duration <= 0) {
            return;
        }
        Notification.ProgressStyle style = new Notification.ProgressStyle()
                .setProgress((int) getPosition())
                .setStyledByProgress(true)
                .addProgressSegment(new Notification.ProgressStyle.Segment(
                        (int) duration).setColor(0xFFB84DFF));
        builder.setStyle(style);
    }

    private void shutdown() {
        stopForeground(true);
        stopSelf();
    }

    private class SessionCallback extends MediaSession.Callback {
        @Override
        public void onPlay() {
            if (prepared && !player.isPlaying()) {
                toggle();
            }
        }

        @Override
        public void onPause() {
            if (prepared && player.isPlaying()) {
                toggle();
            }
        }

        @Override
        public void onSkipToNext() {
            next(true);
        }

        @Override
        public void onSkipToPrevious() {
            previous();
        }

        @Override
        public void onSeekTo(long pos) {
            seekTo(pos);
        }
    }
}
