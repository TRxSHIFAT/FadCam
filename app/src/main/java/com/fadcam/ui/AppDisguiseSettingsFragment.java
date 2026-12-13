package com.fadcam.ui;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.fadcam.decoy.DecoyGate;
import com.fadcam.decoy.DecoyPin;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

/** App Disguise: calculator decoy launcher icon with PIN unlock. */
public class AppDisguiseSettingsFragment extends SimplePageFragment {

    private MaterialSwitch disguiseSwitch;
    private TextView pinValue;
    private boolean updating = false;

    @Override
    protected String pageTitle() {
        return "App Disguise";
    }

    @Override
    protected void buildContent(@NonNull Context ctx, @NonNull LinearLayout root) {
        root.addView(SettingsPageUi.note(ctx, "Replaces the FadCam icon on your home screen with a working "
                + "calculator. To open FadCam, type your PIN in the calculator and press \"=\". "
                + "Everything else in the calculator is normal arithmetic."));

        LinearLayout card = SettingsPageUi.card(ctx);
        disguiseSwitch = SettingsPageUi.switchRow(ctx, card, "Calculator disguise",
                "Replace the launcher icon with a calculator", DecoyGate.isActive(ctx),
                (b, on) -> onToggle(ctx, on));
        pinValue = SettingsPageUi.valueRow(ctx, card, "Unlock PIN", "4 to 8 digits",
                DecoyGate.hasPin(ctx) ? "Change" : "Set", v -> showPinDialog(ctx, null));
        SettingsPageUi.actionRow(ctx, card, "Locked out? Recovery steps",
                "How to open FadCam or restore the normal icon", v -> showRecovery(ctx));
        root.addView(card);

        root.addView(SettingsPageUi.header(ctx, "Good to know"));
        root.addView(SettingsPageUi.note(ctx, "This changes only the launcher icon and name. The real app name "
                + "still appears in Settings > Apps, and the notification shown while recording and the "
                + "camera / microphone indicators are always visible: they are never hidden or disguised.\n\n"
                + "The PIN is not encryption. It only decides what the calculator icon opens. Notifications, "
                + "shortcuts and widgets still open FadCam directly.\n\n"
                + "Some launchers need a few seconds (or a restart) to refresh the icon."));
    }

    private void onToggle(Context ctx, boolean on) {
        if (updating) return;
        if (!on) {
            DecoyGate.deactivate(ctx);
            Toast.makeText(ctx, "Normal FadCam icon restored", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!DecoyGate.hasPin(ctx)) {
            setSwitch(false);
            showPinDialog(ctx, () -> confirmActivate(ctx));
            return;
        }
        confirmActivate(ctx);
    }

    private void confirmActivate(Context ctx) {
        new MaterialAlertDialogBuilder(ctx)
                .setTitle("Activate calculator disguise?")
                .setMessage("The FadCam icon will be replaced by a Calculator.\n\n"
                        + "To open FadCam: open Calculator, type your PIN, press \"=\".\n\n"
                        + "If you forget the PIN, see \"Locked out? Recovery steps\" first. Remember this "
                        + "screen is reachable only through FadCam itself.")
                .setNegativeButton(android.R.string.cancel, (d, w) -> setSwitch(false))
                .setOnCancelListener(d -> setSwitch(false))
                .setPositiveButton("Activate", (d, w) -> {
                    boolean ok = DecoyGate.activate(ctx);
                    setSwitch(ok);
                    Toast.makeText(ctx, ok ? "Disguise active" : "Could not change the launcher icon",
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void setSwitch(boolean checked) {
        if (disguiseSwitch == null) return;
        updating = true;
        disguiseSwitch.setChecked(checked);
        updating = false;
    }

    private void showPinDialog(Context ctx, Runnable onDone) {
        final EditText pin1 = new EditText(ctx);
        pin1.setHint("New PIN (4-8 digits)");
        pin1.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        final EditText pin2 = new EditText(ctx);
        pin2.setHint("Repeat PIN");
        pin2.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = SettingsPageUi.dp(ctx, 20);
        box.setPadding(p, p / 2, p, 0);
        box.addView(pin1);
        box.addView(pin2);
        new MaterialAlertDialogBuilder(ctx)
                .setTitle("Unlock PIN")
                .setView(box)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String a = pin1.getText().toString().trim();
                    String b = pin2.getText().toString().trim();
                    if (!DecoyPin.isValidFormat(a)) {
                        Toast.makeText(ctx, "PIN must be 4 to 8 digits", Toast.LENGTH_SHORT).show();
                    } else if (!a.equals(b)) {
                        Toast.makeText(ctx, "PINs do not match", Toast.LENGTH_SHORT).show();
                    } else if (DecoyGate.setPin(ctx, a)) {
                        if (pinValue != null) pinValue.setText("Change");
                        Toast.makeText(ctx, "PIN saved", Toast.LENGTH_SHORT).show();
                        if (onDone != null) onDone.run();
                    }
                })
                .show();
    }

    private void showRecovery(Context ctx) {
        String pkg = ctx.getPackageName();
        new MaterialAlertDialogBuilder(ctx)
                .setTitle("Locked out?")
                .setMessage("With root, run in a terminal:\n\n"
                        + "Open FadCam directly:\nsu -c 'am start -n " + pkg + "/com.fadcam.MainActivity'\n\n"
                        + "Restore the normal icon:\nsu -c 'pm enable " + pkg
                        + "/com.fadcam.MainActivity.DefaultIcon'\n"
                        + "su -c 'pm disable " + pkg + "/com.fadcam.MainActivity.DecoyCalculator'\n\n"
                        + "Without root: clearing FadCam's storage in Settings > Apps resets the PIN "
                        + "(and all settings), then the normal icon can be restored from here.")
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
