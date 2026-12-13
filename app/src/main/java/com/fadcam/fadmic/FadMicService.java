package com.fadcam.fadmic;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Audio-only recorder. State is in-process static (the app uses a single process). */
public class FadMicService extends Service {
    private static final String TAG = "FadMicService";
    private static final String CHANNEL = "fadmic_recording";
    private static final int NOTIFICATION_ID = 4711;

    public static final String ACTION_START = "com.fadcam.fadmic.START";
    public static final String ACTION_PAUSE = "com.fadcam.fadmic.PAUSE";
    public static final String ACTION_STOP = "com.fadcam.fadmic.STOP";

    public enum State { IDLE, RECORDING, PAUSED }

    private static volatile State state = State.IDLE;
    private static volatile long accumulatedMs;
    private static volatile long segmentStart;
    private static volatile int amplitude;

    public static State getState() { return state; }
    public static int getAmplitude() { return state == State.RECORDING ? amplitude : 0; }
    public static long getElapsedMs() {
        return accumulatedMs + (state == State.RECORDING
                ? SystemClock.elapsedRealtime() - segmentStart : 0);
    }

    /** Camera and screen recording own the mic with priority over FadMic. */
    public static boolean isOtherRecordingActive(android.content.Context context) {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(context);
        String screen = prefs.getScreenRecordingState();
        return prefs.isRecordingInProgress()
                || "IN_PROGRESS".equals(screen) || "PAUSED".equals(screen);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaRecorder recorder;
    private ParcelFileDescriptor descriptor;
    private Uri mediaUri;
    private File legacyFile;
    private PowerManager.WakeLock wakeLock;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (recorder == null) return;
            if (isOtherRecordingActive(FadMicService.this)) {
                toast(R.string.fadmic_stopped_for_video);
                finishRecording();
                return;
            }
            if (state == State.RECORDING) amplitude = recorder.getMaxAmplitude();
            handler.postDelayed(this, 100);
        }
    };

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_START.equals(action)) startRecording();
        else if (ACTION_PAUSE.equals(action)) togglePause();
        else finishRecording();
        return START_NOT_STICKY;
    }

    private void startRecording() {
        if (recorder != null) return;
        try {
            // Must run first: every startForegroundService() needs a startForeground().
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(),
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                            ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE : 0);
            if (isOtherRecordingActive(this)) {
                toast(R.string.fadmic_busy);
                finishRecording();
                return;
            }
            recorder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ? new MediaRecorder(this) : new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(48000);
            recorder.setAudioEncodingBitRate(192000);
            recorder.setAudioChannels(1);
            openOutput();
            recorder.setOnErrorListener((r, what, extra) -> finishRecording());
            recorder.prepare();
            recorder.start();

            wakeLock = getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FadCam:FadMic");
            wakeLock.acquire();
            accumulatedMs = 0;
            segmentStart = SystemClock.elapsedRealtime();
            state = State.RECORDING;
            updateNotification();
            handler.post(tick);
        } catch (Exception e) {
            FLog.e(TAG, "Could not start FadMic", e);
            toast(R.string.fadmic_failed);
            finishRecording();
        }
    }

    private void openOutput() throws Exception {
        String name = "FadMic_"
                + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".m4a";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4");
            values.put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/FadMic");
            values.put(MediaStore.Audio.Media.IS_PENDING, 1);
            mediaUri = getContentResolver().insert(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
            if (mediaUri == null) throw new IllegalStateException("MediaStore insert failed");
            descriptor = getContentResolver().openFileDescriptor(mediaUri, "w");
            if (descriptor == null) throw new IllegalStateException("No file descriptor");
            recorder.setOutputFile(descriptor.getFileDescriptor());
        } else {
            File dir = new File(getExternalFilesDir(null), "FadMic");
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("mkdir failed");
            legacyFile = new File(dir, name);
            recorder.setOutputFile(legacyFile.getAbsolutePath());
        }
    }

    private void togglePause() {
        if (recorder == null) { stopSelf(); return; }
        try {
            if (state == State.RECORDING) {
                recorder.pause();
                accumulatedMs += SystemClock.elapsedRealtime() - segmentStart;
                state = State.PAUSED;
            } else if (state == State.PAUSED) {
                recorder.resume();
                segmentStart = SystemClock.elapsedRealtime();
                state = State.RECORDING;
            }
            updateNotification();
        } catch (IllegalStateException e) {
            FLog.e(TAG, "Pause/resume failed", e);
        }
    }

    /** Safe to call repeatedly and from any failure point. */
    private void finishRecording() {
        handler.removeCallbacks(tick);
        boolean saved = false;
        if (recorder != null) {
            try {
                recorder.stop(); // throws if nothing was captured
                saved = true;
            } catch (RuntimeException e) {
                FLog.w(TAG, "Recording discarded", e);
            }
            recorder.release();
            recorder = null;
        }
        try {
            if (descriptor != null) descriptor.close();
        } catch (Exception e) {
            FLog.w(TAG, "Close failed", e);
        }
        descriptor = null;
        if (mediaUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (saved) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Audio.Media.IS_PENDING, 0);
                getContentResolver().update(mediaUri, values, null, null);
            } else {
                getContentResolver().delete(mediaUri, null, null);
            }
        }
        if (!saved && legacyFile != null && legacyFile.exists() && !legacyFile.delete()) {
            FLog.w(TAG, "Could not delete empty file");
        }
        if (saved) toast(R.string.fadmic_saved);
        mediaUri = null;
        legacyFile = null;
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
        state = State.IDLE;
        accumulatedMs = 0;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (recorder != null) finishRecording();
        super.onDestroy();
    }

    private Notification buildNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel(CHANNEL, getString(R.string.fadmic_title),
                            NotificationManager.IMPORTANCE_LOW));
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, FadMicActivity.class), PendingIntent.FLAG_IMMUTABLE);
        boolean paused = state == State.PAUSED;
        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle(getString(R.string.fadmic_title))
                .setContentText(getString(paused ? R.string.fadmic_paused : R.string.fadmic_recording))
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(0, getString(paused ? R.string.fadmic_resume : R.string.fadmic_pause),
                        servicePendingIntent(1, ACTION_PAUSE))
                .addAction(0, getString(R.string.fadmic_stop), servicePendingIntent(2, ACTION_STOP))
                .build();
    }

    private PendingIntent servicePendingIntent(int code, String action) {
        return PendingIntent.getService(this, code,
                new Intent(this, FadMicService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private void updateNotification() {
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, buildNotification());
    }

    private void toast(int message) {
        Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show();
    }
}
