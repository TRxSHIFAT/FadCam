package com.fadcam.fadmic;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

import java.util.Locale;

public class FadMicActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView timer;
    private ProgressBar level;
    private Button main;
    private Button stop;

    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) send(FadMicService.ACTION_START);
                else Toast.makeText(this, R.string.fadmic_need_permission, Toast.LENGTH_LONG).show();
            });

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            FadMicService.State state = FadMicService.getState();
            long s = FadMicService.getElapsedMs() / 1000;
            timer.setText(String.format(Locale.US, "%02d:%02d:%02d",
                    s / 3600, (s / 60) % 60, s % 60));
            level.setProgress(FadMicService.getAmplitude());
            main.setText(state == FadMicService.State.IDLE ? R.string.fadmic_start
                    : state == FadMicService.State.PAUSED ? R.string.fadmic_resume
                    : R.string.fadmic_pause);
            stop.setEnabled(state != FadMicService.State.IDLE);
            handler.postDelayed(this, 100);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);

        TextView title = text(24);
        title.setText(R.string.fadmic_title);
        timer = text(48);
        level = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        level.setMax(32767);
        main = new Button(this);
        main.setOnClickListener(v -> onMainClicked());
        stop = new Button(this);
        stop.setText(R.string.fadmic_stop);
        stop.setOnClickListener(v -> send(FadMicService.ACTION_STOP));
        TextView hint = text(14);
        hint.setText(R.string.fadmic_location_hint);

        for (View view : new View[]{title, timer, level, main, stop, hint}) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = pad;
            root.addView(view, params);
        }
        setContentView(root);
    }

    private TextView text(int sp) {
        TextView view = new TextView(this);
        view.setTextSize(sp);
        view.setTextColor(Color.WHITE);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private void onMainClicked() {
        if (FadMicService.getState() != FadMicService.State.IDLE) {
            send(FadMicService.ACTION_PAUSE);
        } else if (FadMicService.isOtherRecordingActive(this)) {
            Toast.makeText(this, R.string.fadmic_busy, Toast.LENGTH_SHORT).show();
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO);
        } else {
            send(FadMicService.ACTION_START);
        }
    }

    private void send(String action) {
        Intent intent = new Intent(this, FadMicService.class).setAction(action);
        if (FadMicService.ACTION_START.equals(action)) {
            ContextCompat.startForegroundService(this, intent);
        } else {
            startService(intent);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        handler.post(refresh);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(refresh);
        super.onStop();
    }
}
