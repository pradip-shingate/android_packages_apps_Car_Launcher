/*
 * Copyright (C) 2026 Nodelytic
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.car.carlauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * RPI5_CAR: hides and shows the system bars from the launcher's Admin button.
 *
 * <p>Clicking Admin asks for a 4-digit passkey ({@code R.string.rpi5_admin_passkey}). If it is
 * correct, the system bars are toggled: shown if they were hidden, hidden if they were shown.
 *
 * <p>Visibility is driven by the global setting {@link #SETTING_SYSTEM_BAR_VISIBILITY}, which
 * CarSystemUI's BarControlPolicy
 * watches and applies immediately. This needs the rpi5 overlays that set
 * config_remoteInsetsControllerControlsSystemBars and config_systemBarPersistency=3 (see
 * device/brcm/rpi5/car/overlay). The setting is global, so the state survives reboots and
 * applies to every user. Writing it needs WRITE_SECURE_SETTINGS, which this platform-signed
 * app is granted.
 */
final class AdminModeController {
    private static final String TAG = "CarLauncher.Admin";

    /**
     * Same key as the hidden CarSettings.Global.SYSTEM_BAR_VISIBILITY_OVERRIDE, spelled out so
     * this doesn't depend on a hidden API.
     */
    private static final String SETTING_SYSTEM_BAR_VISIBILITY =
            "android.car.SYSTEM_BAR_VISIBILITY_OVERRIDE";

    /** Hide the status and navigation bars for every app. */
    private static final String VALUE_BARS_HIDDEN = "immersive.full=*";
    /**
     * Show the bars. An empty string rather than null, so that "never set" (null) can still be
     * told apart and defaulted to hidden on first boot.
     */
    private static final String VALUE_BARS_SHOWN = "";
    private static final int PASSKEY_LENGTH = 4;

    private final Activity mActivity;
    private final ContentResolver mResolver;
    private AlertDialog mDialog;

    AdminModeController(Activity activity) {
        mActivity = activity;
        mResolver = activity.getContentResolver();
    }

    /** Hides the bars on first boot, before anyone has used the Admin button. */
    void applyDefaultIfUnset() {
        if (getSetting() == null) {
            Log.i(TAG, "System bar visibility not set yet, hiding the bars by default");
            putSetting(VALUE_BARS_HIDDEN);
        }
    }

    /** Called when the Admin button is clicked: asks for the passkey, then toggles the bars. */
    void onAdminClicked() {
        if (mDialog != null && mDialog.isShowing()) {
            return;
        }
        boolean barsHidden = areBarsHidden();

        EditText passkeyInput = new EditText(mActivity);
        passkeyInput.setInputType(
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        passkeyInput.setFilters(new InputFilter[] {new InputFilter.LengthFilter(PASSKEY_LENGTH)});
        passkeyInput.setHint(R.string.rpi5_admin_passkey_hint);

        mDialog = new AlertDialog.Builder(mActivity)
                .setTitle(barsHidden ? R.string.rpi5_admin_dialog_title_show
                        : R.string.rpi5_admin_dialog_title_hide)
                .setView(passkeyInput)
                .setPositiveButton(R.string.rpi5_admin_ok, (dialog, which) ->
                        onPasskeyEntered(passkeyInput.getText().toString(), barsHidden))
                .setNegativeButton(R.string.rpi5_admin_cancel, null)
                .create();
        mDialog.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        mDialog.show();
        passkeyInput.requestFocus();
    }

    /** Dismisses the passkey dialog, e.g. when the launcher is destroyed. */
    void release() {
        if (mDialog != null) {
            mDialog.dismiss();
            mDialog = null;
        }
    }

    private void onPasskeyEntered(String entered, boolean barsWereHidden) {
        if (!isPasskeyCorrect(entered)) {
            Log.w(TAG, "Wrong admin passkey entered");
            Toast.makeText(mActivity, R.string.rpi5_admin_wrong_passkey, Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        boolean hide = !barsWereHidden;
        if (putSetting(hide ? VALUE_BARS_HIDDEN : VALUE_BARS_SHOWN)) {
            Log.i(TAG, "Admin " + (hide ? "hid" : "showed") + " the system bars");
            Toast.makeText(mActivity,
                    hide ? R.string.rpi5_admin_bars_hidden : R.string.rpi5_admin_bars_shown,
                    Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isPasskeyCorrect(String entered) {
        String expected = mActivity.getString(R.string.rpi5_admin_passkey);
        // Constant-time comparison, so the check doesn't leak how many digits matched.
        return entered.length() == PASSKEY_LENGTH && MessageDigest.isEqual(
                entered.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    private boolean areBarsHidden() {
        return VALUE_BARS_HIDDEN.equals(getSetting());
    }

    private String getSetting() {
        return Settings.Global.getString(mResolver, SETTING_SYSTEM_BAR_VISIBILITY);
    }

    private boolean putSetting(String value) {
        try {
            return Settings.Global.putString(mResolver, SETTING_SYSTEM_BAR_VISIBILITY,
                    value);
        } catch (SecurityException e) {
            Log.e(TAG, "Can't change system bar visibility; is WRITE_SECURE_SETTINGS granted?",
                    e);
            return false;
        }
    }
}
