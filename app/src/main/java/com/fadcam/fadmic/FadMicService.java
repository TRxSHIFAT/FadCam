package com.fadcam.fadmic;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import com.fadcam.Constants;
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

    public static final String ACTION_DISCARD = "com.fadcam.fadmic.DISCARD";
    static final String PREF_NOISE = "fadmic_noise", PREF_QUALITY = "fadmic_quality",
            PREF_AUTO_STOP = "fadmic_auto_stop_min", PREF_MIC = "fadmic_mic_id";
    /** Voice, Standard, High: {bitrate, sample rate, channels}. */
    static final int[][] QUALITY = {{96_000, 44_100, 1}, {192_000, 48_000, 2}, {320_000, 48_000, 2}};

    static int quality(android.content.SharedPreferences prefs) {
        return Math.max(0, Math.min(2, prefs.getInt(PREF_QUALITY, 2)));
    }

    private boolean discard;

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
    private File outputFile; // "temp_" prefix hides it from Records until it is complete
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
            int limit = SharedPreferencesManager.getInstance(FadMicService.this)
                    .sharedPreferences.getInt(PREF_AUTO_STOP, 0);
            if (limit > 0 && getElapsedMs() >= limit * 60_000L) {
                finishRecording();
                return;
            }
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
        else if (ACTION_DISCARD.equals(action)) { discard = true; finishRecording(); }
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
            android.content.SharedPreferences prefs =
                    SharedPreferencesManager.getInstance(this).sharedPreferences;
            int[] quality = QUALITY[quality(prefs)];
            discard = false;
            recorder.setAudioSource(prefs.getBoolean(PREF_NOISE, false)
                    ? MediaRecorder.AudioSource.VOICE_COMMUNICATION : MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(quality[1]);
            recorder.setAudioEncodingBitRate(quality[0]);
            recorder.setAudioChannels(quality[2]);
            openOutput();
            recorder.setOnErrorListener((r, what, extra) -> finishRecording());
            recorder.prepare();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                int wanted = prefs.getInt(PREF_MIC, -1);
                for (android.media.AudioDeviceInfo device : getSystemService(android.media.AudioManager.class)
                        .getDevices(android.media.AudioManager.GET_DEVICES_INPUTS)) {
                    if (device.getId() == wanted) recorder.setPreferredDevice(device);
                }
            }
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
        File external = getExternalFilesDir(null);
        if (external == null) throw new IllegalStateException("Storage unavailable");
        File dir = new File(new File(external, Constants.RECORDING_DIRECTORY),
                Constants.RECORDING_SUBDIR_FADMIC);
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("mkdir failed");
        outputFile = new File(dir, "temp_FadMic_"
                + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date())
                + Constants.AUDIO_FILE_EXTENSION);
        recorder.setOutputFile(outputFile.getAbsolutePath());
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
        if (outputFile != null && outputFile.exists()) {
            if (saved && !discard) {
                File finalFile = new File(outputFile.getParentFile(),
                        outputFile.getName().substring("temp_".length()));
                saved = outputFile.renameTo(finalFile);
                if (saved) {
                    com.fadcam.data.VideoIndexRepository.getInstance(this).invalidateIndex();
                    notifyRecords(finalFile);
                }
            } else if (!outputFile.delete()) {
                FLog.w(TAG, "Could not delete empty file");
            }
        }
        if (discard) saved = false;
        if (saved) toast(R.string.fadmic_saved);
        outputFile = null;
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
        state = State.IDLE;
        accumulatedMs = 0;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void notifyRecords(File file) {
        sendBroadcast(new Intent(Constants.ACTION_RECORDING_COMPLETE)
                .setPackage(getPackageName())
                .putExtra(Constants.EXTRA_RECORDING_SUCCESS, true)
                .putExtra(Constants.EXTRA_RECORDING_URI_STRING,
                        android.net.Uri.fromFile(file).toString()));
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
                new Intent(this, com.fadcam.MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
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
