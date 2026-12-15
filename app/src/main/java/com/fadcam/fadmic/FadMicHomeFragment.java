package com.fadcam.fadmic;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.HomeFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * FadMic on the shared Home screen. Header, clock, storage, stats and elapsed cards come
 * from HomeFragment; only the preview, tool tiles and control buttons differ.
 */
public class FadMicHomeFragment extends HomeFragment {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FadMicWaveView wave;
    private FadMicService.State shownState;

    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) send(FadMicService.ACTION_START);
                else toast(R.string.fadmic_need_permission);
            });

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            render();
            handler.postDelayed(this, 100);
        }
    };

    // Camera-specific behaviour of the base screen is switched off.
    @Override protected boolean suppressDefaultCameraRowUpdates() { return true; }
    @Override protected boolean suppressDefaultElapsedRowUpdates() { return true; }
    @Override protected boolean suppressDefaultTimeLeftRowUpdates() { return true; }
    @Override protected boolean usesModeSpecificPreviewBehavior() { return true; }
    @Override protected void updateModeSpecificPreviewVisibility() { }
    @Override protected void fetchRecordingState() { }
    @Override protected void registerBroadcastReceivers() { }
    @Override protected void resetUIButtonsToIdleState() { shownState = null; }
    @Override protected void updateStartButtonAvailability() { shownState = null; }
    @Override protected void updateStartStopButtonForFoldedState() { shownState = null; }

    @Override
    protected boolean isModePausedForElapsedAppearance() {
        return FadMicService.getState() == FadMicService.State.PAUSED;
    }

    @Override
    protected boolean isModeRecordingForElapsedAppearance() {
        return FadMicService.getState() == FadMicService.State.RECORDING;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        shownState = null;

        ViewGroup preview = view.findViewById(R.id.cardPreview);
        wave = new FadMicWaveView(requireContext(), null);
        wave.setClickable(true); // keeps preview gestures from reaching the camera card
        preview.addView(wave, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View cameraTiles = view.findViewById(R.id.includeRecordingTiles);
        ViewGroup tileParent = (ViewGroup) cameraTiles.getParent();
        cameraTiles.setVisibility(View.GONE);
        getLayoutInflater().inflate(R.layout.fadmic_tiles, tileParent, true);
        ((TextView) view.findViewById(R.id.tv_recording_controls_title)).setText(R.string.fadmic_title);

        view.findViewById(R.id.tileFadMicNoise).setOnClickListener(v -> ifIdle(() ->
                prefs().edit().putBoolean(FadMicService.PREF_NOISE,
                        !prefs().getBoolean(FadMicService.PREF_NOISE, false)).apply()));
        view.findViewById(R.id.tileFadMicQuality).setOnClickListener(v -> ifIdle(() ->
                prefs().edit().putInt(FadMicService.PREF_QUALITY,
                        (FadMicService.quality(prefs()) + 1) % 3).apply()));
        view.findViewById(R.id.tileFadMicTimer).setOnClickListener(v -> {
            int now = prefs().getInt(FadMicService.PREF_AUTO_STOP, 0);
            int next = now == 0 ? 15 : now == 15 ? 30 : now == 30 ? 60 : 0;
            prefs().edit().putInt(FadMicService.PREF_AUTO_STOP, next).apply();
            shownState = null;
        });

        view.findViewById(R.id.rowCamera).setOnClickListener(v -> pickMicrophone());
        view.findViewById(R.id.buttonCamSwitch).setOnClickListener(v -> pickMicrophone());
        view.findViewById(R.id.buttonStartStop).setOnClickListener(v -> onStartStop());
        view.findViewById(R.id.buttonPauseResume)
                .setOnClickListener(v -> send(FadMicService.ACTION_PAUSE));
        view.findViewById(R.id.buttonTorchSwitch).setOnClickListener(v -> confirmDiscard());
    }

    private SharedPreferences prefs() {
        return SharedPreferencesManager.getInstance(requireContext()).sharedPreferences;
    }

    private void toast(int message) {
        if (getContext() != null) Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }

    private void ifIdle(Runnable change) {
        if (FadMicService.getState() != FadMicService.State.IDLE) {
            toast(R.string.fadmic_locked);
            return;
        }
        change.run();
        shownState = null;
    }

    private void pickMicrophone() {
        ifIdle(() -> {
            List<CharSequence> names = new ArrayList<>();
            List<Integer> ids = new ArrayList<>();
            names.add(getString(R.string.fadmic_mic_default));
            ids.add(-1);
            AudioManager audio = requireContext().getSystemService(AudioManager.class);
            for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                int type = device.getType();
                if (type == AudioDeviceInfo.TYPE_BUILTIN_MIC
                        || type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || type == AudioDeviceInfo.TYPE_USB_DEVICE
                        || type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                    String address = android.os.Build.VERSION.SDK_INT >= 28 ? device.getAddress() : "";
                    names.add((type == AudioDeviceInfo.TYPE_BUILTIN_MIC ? "Phone " + address
                            : device.getProductName().toString()).trim());
                    ids.add(device.getId());
                }
            }
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.fadmic_mic)
                    .setItems(names.toArray(new CharSequence[0]), (dialog, which) -> {
                        prefs().edit().putInt(FadMicService.PREF_MIC, ids.get(which)).apply();
                        shownState = null;
                    })
                    .show();
        });
    }

    private void confirmDiscard() {
        if (FadMicService.getState() == FadMicService.State.IDLE) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.fadmic_discard_title)
                .setPositiveButton(R.string.fadmic_discard,
                        (dialog, which) -> send(FadMicService.ACTION_DISCARD))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void onStartStop() {
        if (FadMicService.getState() != FadMicService.State.IDLE) {
            send(FadMicService.ACTION_STOP);
        } else if (FadMicService.isOtherRecordingActive(requireContext())) {
            toast(R.string.fadmic_busy);
        } else if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO);
        } else {
            send(FadMicService.ACTION_START);
        }
    }

    private void send(String action) {
        if (getContext() == null) return;
        Intent intent = new Intent(getContext(), FadMicService.class).setAction(action);
        if (FadMicService.ACTION_START.equals(action)) {
            ContextCompat.startForegroundService(getContext(), intent);
        } else if (FadMicService.getState() != FadMicService.State.IDLE) {
            getContext().startService(intent);
        }
    }

    private void visibility(int id, int value) {
        View view = getView() == null ? null : getView().findViewById(id);
        if (view != null && view.getVisibility() != value) view.setVisibility(value);
    }

    private void tile(int id, CharSequence label, boolean on) {
        ViewGroup tile = requireView().findViewById(id);
        ((TextView) tile.getChildAt(1)).setText(label);
        tile.setAlpha(on ? 1f : 0.6f);
    }

    private void render() {
        View root = getView();
        if (root == null || wave == null) return;
        FadMicService.State state = FadMicService.getState();
        boolean active = state != FadMicService.State.IDLE;
        boolean paused = state == FadMicService.State.PAUSED;

        // The base screen may re-show camera views, so hide them on every tick.
        ViewGroup preview = root.findViewById(R.id.cardPreview);
        for (int i = 0; i < preview.getChildCount(); i++) {
            View child = preview.getChildAt(i);
            if (child != wave && child.getVisibility() != View.GONE) child.setVisibility(View.GONE);
        }
        visibility(R.id.mirror_btn_wrapper, View.GONE);
        visibility(R.id.fadrec_mute_wrapper, View.GONE);
        visibility(R.id.torch_status_label, View.GONE);
        if (!paused) wave.push(FadMicService.getAmplitude());

        long s = FadMicService.getElapsedMs() / 1000;
        renderElapsedDisplay(s >= 3600
                ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%02d:%02d", s / 60, s % 60), false);

        // Free space changes slowly; refresh the estimate even while idle.
        int[] quality = FadMicService.QUALITY[FadMicService.quality(prefs())];
        java.io.File storage = requireContext().getExternalFilesDir(null);
        long left = storage == null ? 0 : storage.getUsableSpace() / (quality[0] / 8);
        ((TextView) root.findViewById(R.id.tvEstimateTitle)).setText(String.format(Locale.US,
                "%dd %dh %dm", left / 86400, left % 86400 / 3600, left % 3600 / 60));
        ((TextView) root.findViewById(R.id.tvEstimateSubtitle)).setText(R.string.recording_time_left);

        MaterialButton start = root.findViewById(R.id.buttonStartStop);
        MaterialButton pause = root.findViewById(R.id.buttonPauseResume);
        MaterialButton mic = root.findViewById(R.id.buttonCamSwitch);
        MaterialButton discard = root.findViewById(R.id.buttonTorchSwitch);
        pause.setEnabled(active);
        mic.setEnabled(!active);
        discard.setEnabled(active);
        if (state == shownState) return;
        shownState = state;

        String[] names = {"Voice", "Standard", "High"};
        ((TextView) root.findViewById(R.id.tvCameraTitle)).setText(R.string.fadmic_title);
        ((TextView) root.findViewById(R.id.tvCameraSubtitle)).setText(String.format(Locale.US,
                "M4A · %d kbps · %s", quality[0] / 1000, quality[2] == 2 ? "Stereo" : "Mono"));
        ((android.widget.ImageView) root.findViewById(R.id.ivCameraIcon)).setImageResource(R.drawable.ic_mic);

        start.setText(getString(active ? R.string.fadmic_stop : R.string.fadmic_record));
        start.setIconResource(active ? R.drawable.stop_rounded : R.drawable.play_button_rounded);
        start.setBackgroundResource(R.drawable.control_button_bg_red);
        start.setBackgroundTintList(null);
        start.setEnabled(true);
        pause.setIconResource(paused ? R.drawable.play_button_rounded : R.drawable.pause_rounded);
        mic.setIconResource(R.drawable.ic_mic);
        discard.setIconResource(R.drawable.ic_delete);
        visibility(R.id.buttonTorchSwitch, View.VISIBLE);
        visibility(R.id.buttonCamSwitch, View.VISIBLE);

        boolean noise = prefs().getBoolean(FadMicService.PREF_NOISE, false);
        int minutes = prefs().getInt(FadMicService.PREF_AUTO_STOP, 0);
        tile(R.id.tileFadMicNoise, getString(R.string.fadmic_noise), noise);
        tile(R.id.tileFadMicQuality, names[FadMicService.quality(prefs())], true);
        tile(R.id.tileFadMicTimer, minutes == 0 ? getString(R.string.fadmic_auto_stop)
                : getString(R.string.fadmic_minutes, minutes), minutes > 0);
        if (!active) updateStats();
    }

    private void startRefreshing() {
        handler.removeCallbacks(refresh);
        if (isHidden() || !isResumed()) return;
        shownState = null;
        handler.post(refresh);
    }

    @Override
    public void onResume() {
        super.onResume();
        startRefreshing();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) handler.removeCallbacks(refresh);
        else startRefreshing();
    }

    @Override
    public void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacks(refresh);
        wave = null;
        super.onDestroyView();
    }
}
