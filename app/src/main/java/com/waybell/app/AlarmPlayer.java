package com.waybell.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;

/** Plays a looping alarm while the owning foreground service is active. */
public final class AlarmPlayer {
    private static final long[] VIBRATION_PATTERN = {0, 700, 400};

    private final Context context;
    private final AudioManager audioManager;
    private final Object lock = new Object();
    private MediaPlayer player;
    private Vibrator vibrator;
    private AudioFocusRequest focusRequest;
    private int generation;
    private boolean stopped = true;

    public AlarmPlayer(Context context) {
        this.context = context.getApplicationContext();
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
    }

    /** Starts playback. An empty or invalid URI uses the system default alarm sound. */
    public void play(String sound) {
        final int run;
        synchronized (lock) {
            stopLocked();
            stopped = false;
            run = ++generation;
            requestAudioFocus();
            startVibration();
            prepare(soundUri(sound), run, false);
        }
    }

    public void stop() {
        synchronized (lock) {
            stopLocked();
            generation++;
            stopped = true;
        }
    }

    private void stopLocked() {
        if (player != null) {
            MediaPlayer old = player;
            player = null;
            try {
                old.setOnPreparedListener(null);
                old.setOnErrorListener(null);
                old.setOnCompletionListener(null);
            } catch (RuntimeException ignored) {
            }
            try {
                old.stop();
            } catch (RuntimeException ignored) {
            }
            try {
                old.reset();
            } catch (RuntimeException ignored) {
            }
            try {
                old.release();
            } catch (RuntimeException ignored) {
            }
        }
        if (vibrator != null) {
            try {
                vibrator.cancel();
            } catch (RuntimeException ignored) {
            }
            vibrator = null;
        }
        abandonAudioFocus();
    }

    private Uri soundUri(String sound) {
        if (sound != null && !sound.trim().isEmpty()) {
            try {
                Uri uri = Uri.parse(sound.trim());
                if (uri != null) return uri;
            } catch (RuntimeException ignored) {
            }
        }
        Uri alarm = Settings.System.DEFAULT_ALARM_ALERT_URI;
        return alarm != null ? alarm : Settings.System.DEFAULT_NOTIFICATION_URI;
    }

    private Uri defaultUri() {
        Uri alarm = Settings.System.DEFAULT_ALARM_ALERT_URI;
        return alarm != null ? alarm : Settings.System.DEFAULT_NOTIFICATION_URI;
    }

    private void prepare(Uri uri, int run, boolean usingFallback) {
        if (stopped || generation != run || uri == null) return;
        MediaPlayer next = new MediaPlayer();
        player = next;
        next.setAudioAttributes(
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
        next.setWakeMode(context, android.os.PowerManager.PARTIAL_WAKE_LOCK);
        next.setLooping(true);
        next.setOnPreparedListener(
                mp -> {
                    synchronized (lock) {
                        if (stopped || generation != run || player != mp) {
                            mp.release();
                            return;
                        }
                        try {
                            mp.start();
                        } catch (RuntimeException e) {
                            handleFailure(mp, run, usingFallback);
                        }
                    }
                });
        next.setOnErrorListener(
                (mp, what, extra) -> {
                    synchronized (lock) {
                        handleFailure(mp, run, usingFallback);
                    }
                    return true;
                });
        try {
            next.setDataSource(context, uri);
            next.prepareAsync();
        } catch (Exception e) {
            handleFailure(next, run, usingFallback);
        }
    }

    private void handleFailure(MediaPlayer failed, int run, boolean usingFallback) {
        if (generation != run || stopped || player != failed) return;
        player = null;
        try {
            failed.reset();
        } catch (RuntimeException ignored) {
        }
        try {
            failed.release();
        } catch (RuntimeException ignored) {
        }
        Uri fallback = defaultUri();
        if (!usingFallback && fallback != null) prepare(fallback, run, true);
    }

    private void requestAudioFocus() {
        if (audioManager == null) return;
        AudioAttributes attributes =
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build();
        focusRequest =
                new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(attributes)
                        .setOnAudioFocusChangeListener(change -> {})
                        .setWillPauseWhenDucked(true)
                        .build();
        audioManager.requestAudioFocus(focusRequest);
    }

    private void abandonAudioFocus() {
        if (audioManager != null && focusRequest != null) {
            try {
                audioManager.abandonAudioFocusRequest(focusRequest);
            } catch (RuntimeException ignored) {
            }
            focusRequest = null;
        }
    }

    private void startVibration() {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager manager =
                        (VibratorManager)
                                context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vibrator = manager != null ? manager.getDefaultVibrator() : null;
            } else {
                vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, 0));
            }
        } catch (RuntimeException ignored) {
        }
    }
}
