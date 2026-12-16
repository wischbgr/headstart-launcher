package de.wischbgr.headstart.settings;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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

    private MtkBlocker blocker;
    /** A root change of the blocker is running. */
    private boolean blockerBusy;
    private final ExecutorService rootExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String[]> pickImage = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) startActivity(new Intent(this, CropActivity.class).setData(uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            });

    private final ActivityResultLauncher<String> backupTo = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"), this::writeBackup);
    private final ActivityResultLauncher<String[]> restoreFrom = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::readBackup);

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

        section(R.string.section_backup);
        row(R.string.backup_save, () -> getString(R.string.backup_save_summary), v -> backupTo.launch(
                "headstart-backup-" + new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new java.util.Date()) + ".json"));
        row(R.string.backup_restore, () -> getString(R.string.backup_restore_summary),
                v -> restoreFrom.launch(new String[]{"application/json", "application/octet-stream", "text/*"}));

        section(R.string.section_debug);
        switchRow(R.string.show_fps, prefs::isShowFps, prefs::setShowFps);

        section(R.string.section_about);
        row(R.string.version, () -> BuildConfig.VERSION_NAME, null);
        row(R.string.about_source, () -> getString(R.string.about_source_summary), v -> openSourcePage());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAll();
    }

    // --- Backup ---------------------------------------------------------------------------------

    private void writeBackup(android.net.Uri uri) {
        if (uri == null) return;
        rootExecutor.execute(() -> {
            boolean ok;
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new java.io.IOException("no stream");
                Backup.write(this, out);
                ok = true;
            } catch (Exception e) {
                android.util.Log.w("Settings", "backup failed", e);
                ok = false;
            }
            boolean done = ok;
            runOnUiThread(() -> Toast.makeText(this, done ? R.string.backup_saved : R.string.backup_save_failed,
                    Toast.LENGTH_LONG).show());
        });
    }

    private void readBackup(android.net.Uri uri) {
        if (uri == null) return;
        rootExecutor.execute(() -> {
            Backup.Contents contents;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException("no stream");
                contents = Backup.read(in);
            } catch (Exception e) {
                android.util.Log.w("Settings", "reading backup failed", e);
                contents = null;
            }
            Backup.Contents read = contents;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (read == null) {
                    Toast.makeText(this, R.string.backup_invalid, Toast.LENGTH_LONG).show();
                    return;
                }
                String when = read.created > 0 ? android.text.format.DateFormat.getMediumDateFormat(this)
                        .format(new java.util.Date(read.created)) + " " + android.text.format.DateFormat
                        .getTimeFormat(this).format(new java.util.Date(read.created)) : "?";
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.backup_restore_title)
                        .setMessage(getString(R.string.backup_restore_message, when, read.app,
                                getResources().getQuantityString(R.plurals.backup_items, read.items, read.items)))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.backup_restore_confirm, (d, w) -> restoreBackup(read))
                        .show();
            });
        });
    }

    private void restoreBackup(Backup.Contents contents) {
        try {
            Backup.apply(this, contents);
            Toast.makeText(this, R.string.backup_restored, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            android.util.Log.w("Settings", "restore failed", e);
            Toast.makeText(this, R.string.backup_restore_failed, Toast.LENGTH_LONG).show();
        }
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
        // The switch only shows the state; the change itself is a root command run in Termux.
        sw.setClickable(false);
        sw.setFocusable(false);
        refreshers.add(() -> {
            String value = MtkBlocker.read();
            sw.setChecked(MtkBlocker.isOn(value));
            String text = getString(blockerBusy ? R.string.mtk_blocker_busy
                    : MtkBlocker.isOn(value) ? R.string.mtk_blocker_on : R.string.mtk_blocker_off);
            if (!blockerBusy && blocker.needsReboot(value)) text += "\n" + getString(R.string.mtk_blocker_reboot_pending);
            sum.setText(text);
        });
        v.setOnClickListener(x -> toggleBlocker());
        list.addView(v);
    }

    /** Flips the blocker with Headstart's own root if allowed, else hands the command to Termux. */
    private void toggleBlocker() {
        if (blockerBusy) return;
        String value = MtkBlocker.read();
        boolean on = !MtkBlocker.isOn(value);
        blocker.beforeChange(value);
        blockerBusy = true;
        refreshAll();
        rootExecutor.execute(() -> {
            boolean done = MtkBlocker.setWithRoot(on);
            runOnUiThread(() -> {
                blockerBusy = false;
                if (isDestroyed()) return;
                refreshAll();
                if (!done) {
                    copyBlockerCommand(on);
                } else if (blocker.needsReboot(MtkBlocker.read())) {
                    rebootDialog(on);
                } else {
                    Toast.makeText(this, on ? R.string.mtk_blocker_now_on : R.string.mtk_blocker_now_off,
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void rebootDialog(boolean on) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(on ? R.string.mtk_blocker_now_on : R.string.mtk_blocker_now_off)
                .setMessage(R.string.mtk_blocker_reboot_message)
                .setPositiveButton(R.string.reboot_now, (d, w) -> rootExecutor.execute(() -> {
                    if (!MtkBlocker.runRoot("reboot")) {
                        runOnUiThread(() -> Toast.makeText(this, R.string.reboot_failed, Toast.LENGTH_LONG).show());
                    }
                }))
                .setNegativeButton(R.string.later, null)
                .show();
    }

    /** Fallback without root: copies the command that sets the blocker and opens Termux to paste it. */
    private void copyBlockerCommand(boolean on) {
        String command = MtkBlocker.command(on);
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.mtk_blocker), command));
        Intent termux = getPackageManager().getLaunchIntentForPackage(MtkBlocker.TERMUX);
        if (termux != null) {
            startActivity(termux);
            Toast.makeText(this, getString(R.string.mtk_blocker_copied, command), Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, getString(R.string.mtk_blocker_copied_no_termux, command), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        rootExecutor.shutdown();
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

    private static final String SOURCE_URL = "https://github.com/wischbgr/headstart-launcher";

    /** The project page in the browser; without one, the address in a toast. */
    private void openSourcePage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(SOURCE_URL)));
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, getString(R.string.about_no_browser, SOURCE_URL), Toast.LENGTH_LONG).show();
        }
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
