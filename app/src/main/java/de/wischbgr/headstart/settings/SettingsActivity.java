package de.wischbgr.headstart.settings;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

import de.wischbgr.headstart.BuildConfig;
import de.wischbgr.headstart.HeadstartApp;
import de.wischbgr.headstart.Prefs;
import de.wischbgr.headstart.R;

/** Launcher settings: grid sizes, background, hidden apps, debug options. */
public class SettingsActivity extends AppCompatActivity {

    private Prefs prefs;
    private LinearLayout list;
    private final List<Runnable> refreshers = new ArrayList<>();

    private final Handler main = new Handler(Looper.getMainLooper());
    private MtkBlocker blocker;
    /** Run after Termux's RUN_COMMAND permission was granted. */
    private Runnable afterTermuxPermission;
    /** A blocker change is running through Termux. */
    private boolean blockerBusy;

    private final ActivityResultLauncher<String> requestTermux = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                Runnable next = afterTermuxPermission;
                afterTermuxPermission = null;
                if (granted && next != null) next.run();
                else if (!granted) termuxPermissionDialog();
                refreshAll();
            });

    private final ActivityResultLauncher<String[]> pickImage = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) startActivity(new Intent(this, CropActivity.class).setData(uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        prefs = HeadstartApp.get().prefs();
        list = findViewById(R.id.list);

        section(R.string.section_dashboard);
        row(R.string.grid_columns, () -> String.valueOf(prefs.getGridCols()),
                v -> numberDialog(R.string.grid_columns, 4, 96, prefs.getGridCols(), false, prefs::setGridCols));
        row(R.string.grid_rows, () -> String.valueOf(prefs.getGridRows()),
                v -> numberDialog(R.string.grid_rows, 2, 48, prefs.getGridRows(), false, prefs::setGridRows));
        switchRow(R.string.show_labels, prefs::isShowLabels, prefs::setShowLabels);

        section(R.string.section_drawer);
        row(R.string.drawer_columns, () -> autoText(prefs.getDrawerCols()),
                v -> numberDialog(R.string.drawer_columns, 2, 16, prefs.getDrawerCols(), true, prefs::setDrawerCols));
        row(R.string.drawer_rows, () -> autoText(prefs.getDrawerRows()),
                v -> numberDialog(R.string.drawer_rows, 1, 8, prefs.getDrawerRows(), true, prefs::setDrawerRows));
        row(R.string.drawer_style, () -> getString(styleLabel(prefs.getDrawerStyle())), v -> styleDialog());
        row(R.string.hidden_apps, () -> getResources().getQuantityString(R.plurals.hidden_count,
                        prefs.getHiddenApps().size(), prefs.getHiddenApps().size()),
                v -> startActivity(new Intent(this, HiddenAppsActivity.class)));

        section(R.string.section_background);
        row(R.string.bg_color, () -> {
            String hex = String.format(Locale.US, "#%06X", prefs.getBgColor() & 0xFFFFFF);
            return Prefs.BG_COLOR.equals(prefs.getBgMode()) ? getString(R.string.active_value, hex) : hex;
        }, v -> new ColorPickerDialog(this, prefs.getBgColor(), color -> {
                    prefs.setBgColor(color);
                    refreshAll();
                }).show());
        row(R.string.bg_image, () -> Prefs.BG_IMAGE.equals(prefs.getBgMode())
                        ? getString(R.string.bg_image_active) : getString(R.string.bg_image_summary),
                v -> pickImage.launch(new String[]{"image/*"}));
        row(R.string.bg_system, () -> prefs.isBgSystem()
                        ? getString(R.string.bg_system_active) : getString(R.string.bg_system_summary),
                v -> {
                    prefs.setBgSystem();
                    refreshAll();
                    chooseWallpaper();
                });

        blocker = new MtkBlocker(this, prefs.sp());
        if (MtkBlocker.isPresent(MtkBlocker.read())) {
            section(R.string.section_head_unit);
            blockerRow();
        }

        section(R.string.section_debug);
        switchRow(R.string.show_fps, prefs::isShowFps, prefs::setShowFps);
        row(R.string.version, () -> BuildConfig.VERSION_NAME, null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAll();
    }

    /** Android's wallpaper chooser (gallery, wallpapers, live wallpapers, …). */
    private void chooseWallpaper() {
        Intent pick = new Intent(Intent.ACTION_SET_WALLPAPER);
        try {
            startActivity(Intent.createChooser(pick, getString(R.string.bg_system_choose)));
        } catch (android.content.ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, R.string.bg_system_no_picker, android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    // --- MediaTek background-app blocker -----------------------------------------------------

    private void blockerRow() {
        View v = LayoutInflater.from(this).inflate(R.layout.item_setting, list, false);
        ((TextView) v.findViewById(R.id.title)).setText(R.string.mtk_blocker);
        TextView sum = v.findViewById(R.id.summary);
        MaterialSwitch sw = v.findViewById(R.id.toggle);
        // The switch only shows the state; changes go through Termux and may fail.
        sw.setClickable(false);
        sw.setFocusable(false);
        refreshers.add(() -> {
            String value = MtkBlocker.read();
            sw.setChecked(MtkBlocker.isOn(value));
            sw.setEnabled(!blockerBusy);
            v.setEnabled(!blockerBusy);
            String text = getString(blockerBusy ? R.string.mtk_blocker_busy
                    : MtkBlocker.isOn(value) ? R.string.mtk_blocker_on : R.string.mtk_blocker_off);
            if (!blockerBusy && blocker.needsReboot(value)) text += "\n" + getString(R.string.mtk_blocker_reboot_pending);
            sum.setText(text);
        });
        v.setOnClickListener(x -> {
            if (!blockerBusy) setBlocker(!MtkBlocker.isOn(MtkBlocker.read()));
        });
        list.addView(v);
    }

    private void setBlocker(boolean on) {
        if (!TermuxRoot.isInstalled(this)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.termux_missing_title)
                    .setMessage(R.string.termux_missing)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        if (!TermuxRoot.hasPermission(this)) {
            afterTermuxPermission = () -> setBlocker(on);
            requestTermux.launch(TermuxRoot.PERMISSION);
            return;
        }
        String target = on ? "1" : "0";
        String before = MtkBlocker.read();
        blocker.beforeChange(before);
        blockerBusy = true;
        refreshAll();

        long deadline = SystemClock.uptimeMillis() + 15_000;
        Runnable[] stop = new Runnable[1];
        // Success = the property really changed; Termux's result (if any) explains failures.
        Runnable poll = new Runnable() {
            @Override
            public void run() {
                if (!blockerBusy) return;
                if (target.equals(MtkBlocker.read())) {
                    finishBlocker(stop[0], null);
                    if (blocker.needsReboot(target)) rebootDialog();
                } else if (SystemClock.uptimeMillis() > deadline) {
                    finishBlocker(stop[0], getString(R.string.termux_no_answer));
                } else {
                    main.postDelayed(this, 300);
                }
            }
        };
        try {
            stop[0] = TermuxRoot.run(this, "setprop " + MtkBlocker.PROP + " " + target,
                    (exit, out, err, error) -> {
                        if (!blockerBusy) return;
                        if (error != null) {
                            finishBlocker(stop[0], error);
                        } else if (exit != 0) {
                            finishBlocker(stop[0], exit == TermuxRoot.EXIT_NO_SU
                                    ? getString(R.string.termux_no_root)
                                    : getString(R.string.termux_exit, exit, (err + "\n" + out).trim()));
                        } else {
                            main.removeCallbacks(poll);
                            main.post(poll); // check the property right away
                        }
                    });
        } catch (RuntimeException e) {
            finishBlocker(null, e.getMessage() != null ? e.getMessage() : e.toString());
            return;
        }
        main.postDelayed(poll, 300);
    }

    /** Ends a change; {@code error} != null shows what went wrong and how to set Termux up. */
    private void finishBlocker(Runnable stopWaiting, String error) {
        blockerBusy = false;
        if (stopWaiting != null) stopWaiting.run();
        refreshAll();
        if (error == null || isFinishing()) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.mtk_blocker_failed)
                .setMessage(getString(R.string.termux_setup_help, error))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void rebootDialog() {
        if (isFinishing()) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.mtk_blocker_reboot_title)
                .setMessage(R.string.mtk_blocker_reboot_message)
                .setPositiveButton(R.string.reboot_now, (d, w) -> {
                    try {
                        TermuxRoot.run(this, "reboot", null);
                    } catch (RuntimeException e) {
                        Toast.makeText(this, e.toString(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.later, null)
                .show();
    }

    private void termuxPermissionDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.termux_permission_title)
                .setMessage(R.string.termux_permission)
                .setPositiveButton(R.string.open_app_settings, (d, w) -> startActivity(
                        new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", getPackageName(), null))))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void refreshAll() {
        for (Runnable r : refreshers) r.run();
    }

    private static final String[] STYLES = {Prefs.STYLE_DARK, Prefs.STYLE_LIGHT, Prefs.STYLE_TINTED};

    private static int styleLabel(String style) {
        switch (style) {
            case Prefs.STYLE_LIGHT:
                return R.string.style_light;
            case Prefs.STYLE_TINTED:
                return R.string.style_tinted;
            default:
                return R.string.style_dark;
        }
    }

    private void styleDialog() {
        String[] labels = new String[STYLES.length];
        int checked = 0;
        for (int i = 0; i < STYLES.length; i++) {
            labels[i] = getString(styleLabel(STYLES[i]));
            if (STYLES[i].equals(prefs.getDrawerStyle())) checked = i;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.drawer_style)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    prefs.setDrawerStyle(STYLES[which]);
                    refreshAll();
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private String autoText(int v) {
        return v <= 0 ? getString(R.string.auto) : String.valueOf(v);
    }

    private void section(int titleRes) {
        TextView tv = (TextView) LayoutInflater.from(this).inflate(R.layout.item_setting_section, list, false);
        tv.setText(titleRes);
        list.addView(tv);
    }

    private void row(int titleRes, Supplier<String> summary, View.OnClickListener click) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_setting, list, false);
        ((TextView) v.findViewById(R.id.title)).setText(titleRes);
        TextView sum = v.findViewById(R.id.summary);
        refreshers.add(() -> sum.setText(summary.get()));
        v.findViewById(R.id.toggle).setVisibility(View.GONE);
        if (click != null) v.setOnClickListener(click);
        else v.setClickable(false);
        list.addView(v);
    }

    private void switchRow(int titleRes, Supplier<Boolean> get, Consumer<Boolean> set) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_setting, list, false);
        ((TextView) v.findViewById(R.id.title)).setText(titleRes);
        v.findViewById(R.id.summary).setVisibility(View.GONE);
        MaterialSwitch sw = v.findViewById(R.id.toggle);
        refreshers.add(() -> sw.setChecked(get.get()));
        sw.setOnCheckedChangeListener((b, checked) -> {
            if (checked != get.get()) set.accept(checked);
        });
        v.setOnClickListener(x -> sw.toggle());
        list.addView(v);
    }

    /** Number picker dialog. With allowAuto, the first entry means "Auto" (stored as 0). */
    private void numberDialog(int titleRes, int min, int max, int current, boolean allowAuto, Consumer<Integer> set) {
        NumberPicker picker = new NumberPicker(this);
        int lo = allowAuto ? min - 1 : min;
        picker.setMinValue(lo);
        picker.setMaxValue(max);
        if (allowAuto) {
            String[] labels = new String[max - lo + 1];
            labels[0] = getString(R.string.auto);
            for (int i = 1; i < labels.length; i++) labels[i] = String.valueOf(lo + i);
            picker.setDisplayedValues(labels);
            picker.setValue(current <= 0 ? lo : Math.max(min, Math.min(max, current)));
        } else {
            picker.setValue(Math.max(min, Math.min(max, current)));
        }
        picker.setWrapSelectorWheel(false);
        picker.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        new MaterialAlertDialogBuilder(this)
                .setTitle(titleRes)
                .setView(picker)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    int value = picker.getValue();
                    set.accept(allowAuto && value == lo ? 0 : value);
                    refreshAll();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
