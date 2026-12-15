package com.fadcam.decoy;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import com.fadcam.FLog;

/**
 * "Calculator disguise": replaces the launcher icon with a working calculator. Typing the PIN
 * and pressing "=" opens the real app. This only changes the launcher entry: the real app name
 * stays visible in Settings > Apps, and the recording notification / camera-mic indicators are
 * never touched.
 */
public final class DecoyGate {

    private static final String TAG = "DecoyGate";
    private static final String PREFS = "fadcam_decoy";
    private static final String KEY_SALT = "pin_salt";
    private static final String KEY_HASH = "pin_hash";

    /** Alias class names are relative to the Gradle namespace (com.fadcam), not the applicationId. */
    public static final String DECOY_ALIAS = "com.fadcam.MainActivity.DecoyCalculator";
    public static final String DEFAULT_ALIAS = "com.fadcam.MainActivity.DefaultIcon";

    private DecoyGate() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean hasPin(Context c) {
        return prefs(c).getString(KEY_HASH, null) != null;
    }

    public static boolean setPin(Context c, String pin) {
        if (!DecoyPin.isValidFormat(pin)) return false;
        String salt = DecoyPin.newSalt();
        prefs(c).edit().putString(KEY_SALT, salt).putString(KEY_HASH, DecoyPin.hash(salt, pin)).apply();
        return true;
    }

    public static boolean verifyPin(Context c, String pin) {
        SharedPreferences p = prefs(c);
        return DecoyPin.verify(p.getString(KEY_SALT, null), p.getString(KEY_HASH, null), pin);
    }

    public static boolean isActive(Context c) {
        int s = c.getPackageManager().getComponentEnabledSetting(
                new ComponentName(c.getPackageName(), DECOY_ALIAS));
        return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    /** Enables the decoy launcher entry and disables every other launcher alias. Needs a PIN. */
    @SuppressWarnings("deprecation")
    public static boolean activate(Context c) {
        if (!hasPin(c)) return false;
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        try {
            pm.setComponentEnabledSetting(new ComponentName(pkg, DECOY_ALIAS),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            PackageInfo pi = pm.getPackageInfo(pkg,
                    PackageManager.GET_ACTIVITIES | PackageManager.MATCH_DISABLED_COMPONENTS);
            if (pi.activities != null) {
                for (ActivityInfo ai : pi.activities) {
                    if (ai.targetActivity != null && !DECOY_ALIAS.equals(ai.name)) {
                        pm.setComponentEnabledSetting(new ComponentName(pkg, ai.name),
                                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
                    }
                }
            }
            return true;
        } catch (Exception e) {
            FLog.e(TAG, "activate failed", e);
            return false;
        }
    }

    /** Restores the default FadCam launcher icon. */
    public static boolean deactivate(Context c) {
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        try {
            pm.setComponentEnabledSetting(new ComponentName(pkg, DEFAULT_ALIAS),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(new ComponentName(pkg, DECOY_ALIAS),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            return true;
        } catch (Exception e) {
            FLog.e(TAG, "deactivate failed", e);
            return false;
        }
    }
}
