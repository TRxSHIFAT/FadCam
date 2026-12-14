package com.fadcam.fadmic;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.ui.HomeSidebarFragment;
import com.fadcam.ui.helpers.HomeFragmentHelper;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.util.Locale;

/** The Home tab while the mode switcher is on FadMic. */
public class FadMicHomeFragment extends Fragment {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private HomeFragmentHelper helper;
    private TextView timer;
    private TextView status;
    private TextView count;
    private TextView space;
    private ImageView micIcon;
    private FadMicWaveView wave;
    private MaterialButton startStop;
    private MaterialButton pause;
    private FadMicService.State shownState;

    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) send(FadMicService.ACTION_START);
                else if (getContext() != null) {
                    Toast.makeText(getContext(), R.string.fadmic_need_permission, Toast.LENGTH_LONG).show();
                }
            });

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            render();
            handler.postDelayed(this, 80);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_fadmic, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        timer = view.findViewById(R.id.tvFadMicTimer);
        status = view.findViewById(R.id.tvFadMicState);
        count = view.findViewById(R.id.tvFadMicCount);
        space = view.findViewById(R.id.tvFadMicSpace);
        micIcon = view.findViewById(R.id.ivFadMicIcon);
        wave = view.findViewById(R.id.fadmicWave);
        startStop = view.findViewById(R.id.buttonFadMicStartStop);
        pause = view.findViewById(R.id.buttonFadMicPause);
        shownState = null;

        ((ImageView) view.findViewById(R.id.ivAppTitle))
                .setImageResource(com.fadcam.utils.BrandAssets.logo());
        view.findViewById(R.id.btnHamburgerMenu).setOnClickListener(v ->
                HomeSidebarFragment.newInstance().show(getParentFragmentManager(), "HomeSidebar"));
        helper = new HomeFragmentHelper(this);
        helper.initializeComponents(view);

        startStop.setOnClickListener(v -> onStartStop());
        pause.setOnClickListener(v -> send(FadMicService.ACTION_PAUSE));

        View content = view.findViewById(R.id.fadmicContent);
        content.setAlpha(0f);
        content.setTranslationY(32f);
        content.animate().alpha(1f).translationY(0f).setDuration(260)
                .setInterpolator(new FastOutSlowInInterpolator()).start();
    }

    private void onStartStop() {
        if (FadMicService.getState() != FadMicService.State.IDLE) {
            send(FadMicService.ACTION_STOP);
        } else if (FadMicService.isOtherRecordingActive(requireContext())) {
            Toast.makeText(requireContext(), R.string.fadmic_busy, Toast.LENGTH_SHORT).show();
        } else if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO);
        } else {
            send(FadMicService.ACTION_START);
        }
    }

    private void send(String action) {
        Intent intent = new Intent(requireContext(), FadMicService.class).setAction(action);
        if (FadMicService.ACTION_START.equals(action)) {
            ContextCompat.startForegroundService(requireContext(), intent);
        } else {
            requireContext().startService(intent);
        }
    }

    private void render() {
        FadMicService.State state = FadMicService.getState();
        long seconds = FadMicService.getElapsedMs() / 1000;
        timer.setText(String.format(Locale.US, "%02d:%02d:%02d",
                seconds / 3600, (seconds / 60) % 60, seconds % 60));
        int amplitude = FadMicService.getAmplitude();
        if (state != FadMicService.State.PAUSED) wave.push(amplitude);
        float scale = 1f + 0.25f * (float) Math.sqrt(amplitude / 32767f);
        micIcon.animate().scaleX(scale).scaleY(scale).setDuration(80).start();
        if (state == shownState) return;
        shownState = state;

        boolean active = state != FadMicService.State.IDLE;
        boolean paused = state == FadMicService.State.PAUSED;
        status.setText(!active ? R.string.fadmic_ready
                : paused ? R.string.fadmic_paused : R.string.fadmic_recording);
        startStop.setText(active ? R.string.fadmic_stop : R.string.button_start);
        startStop.setIconResource(active ? R.drawable.stop_rounded : R.drawable.play_button_rounded);
        startStop.setBackgroundResource(active
                ? R.drawable.control_button_bg_red : R.drawable.control_button_bg_green);
        pause.setEnabled(active);
        pause.setIconResource(paused ? R.drawable.play_button_rounded : R.drawable.pause_rounded);
        if (!active) updateStats();
    }

    private void updateStats() {
        File external = requireContext().getExternalFilesDir(null);
        if (external == null) return;
        File[] files = new File(new File(external, Constants.RECORDING_DIRECTORY),
                Constants.RECORDING_SUBDIR_FADMIC).listFiles((dir, name) ->
                !name.startsWith("temp_") && name.endsWith(Constants.AUDIO_FILE_EXTENSION));
        count.setText(String.valueOf(files == null ? 0 : files.length));
        space.setText(Formatter.formatShortFileSize(requireContext(), external.getUsableSpace()));
    }

    private void startRefreshing() {
        handler.removeCallbacks(refresh);
        if (timer == null || isHidden() || !isResumed()) return;
        shownState = null; // re-read counts, recordings may have been deleted
        if (helper != null) helper.syncModeSwitcherToCurrentPreference();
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
        if (helper != null) helper.onDestroy();
        helper = null;
        timer = null;
        super.onDestroyView();
    }
}
