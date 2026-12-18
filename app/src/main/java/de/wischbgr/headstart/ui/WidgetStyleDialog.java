package de.wischbgr.headstart.ui;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

import java.util.ArrayList;
import java.util.List;

import de.wischbgr.headstart.HeadstartApp;
import de.wischbgr.headstart.R;
import de.wischbgr.headstart.actions.ActionController;
import de.wischbgr.headstart.actions.WidgetAction;
import de.wischbgr.headstart.model.AppEntry;
import de.wischbgr.headstart.model.DashboardItem;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.settings.ColorPickerDialog;

/**
 * Menu of one dashboard widget: first the widget's own settings, if it has any (see
 * ConfigurableWidget), and for Headstart's widgets without a tap action of their own what a tap
 * and a long press start (see WidgetAction), then its look, like the settings of Device Info's widgets: background
 * (default or a colour), transparency, corner radius and text colour. Every change is shown on the
 * dashboard right away; the dialog sits on the side away from the widget and doesn't dim it.
 * No title and no buttons (the screen is low): Back or a tap outside closes it.
 */
public final class WidgetStyleDialog {

    private final Activity activity;
    private final DashboardItem item;
    private final View target;
    private final Runnable onSave;
    private final float density;
    private final int defaultBg;
    private final float defaultCorner;
    private final boolean hasText;
    private final boolean hasHeader;
    private final List<WidgetSetting> settings;
    private final ActionController actions;
    private final boolean hasActions;
    /** Brings each settings control in line with the item. */
    private final List<Runnable> settingSyncs = new ArrayList<>();

    private Chip bgDefault, bgColour, textWhite, textBlack, textColour, titleShown, titleHidden;
    private Slider transparency, corners;
    private TextView transparencyValue, cornersValue;
    private MaterialButton reset;
    private boolean syncing;
    private boolean changed;

    /**
     * @param target the widget's view on the dashboard (preview)
     * @param onSave called once when the dialog closes after a change
     */
    public WidgetStyleDialog(Activity activity, DashboardItem item, View target, ActionController actions,
                             Runnable onSave) {
        this.activity = activity;
        this.item = item;
        this.target = target;
        this.onSave = onSave;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.defaultBg = WidgetStyler.defaultBackground(target);
        this.defaultCorner = WidgetStyler.defaultCornerDp(target);
        this.hasText = WidgetStyler.hasText(target);
        this.hasHeader = WidgetStyler.hasHeader(target);
        this.settings = WidgetStyler.settings(target);
        this.actions = actions;
        this.hasActions = actions != null && WidgetStyler.hasActions(target);
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    public AlertDialog show() {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(16), dp(4));

        for (WidgetSetting s : settings) settingRow(root, s);
        if (hasActions) {
            actionRow(root, R.string.widget_tap, WidgetAction.K_TAP, WidgetAction.defaultTapName(target));
            actionRow(root, R.string.widget_long_press, WidgetAction.K_LONG, null);
        }
        if (!settings.isEmpty() || hasActions) {
            View divider = new View(activity);
            divider.setBackgroundColor(0x33FFFFFF);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
            dlp.setMargins(0, dp(8), 0, dp(8));
            root.addView(divider, dlp);
        }

        ChipGroup bg = row(root, R.string.style_background, chipGroup());
        bgDefault = chip(bg, hasText ? R.string.style_default : R.string.style_none, v -> {
            item.bgColor = null;
            changedStyle();
        });
        bgColour = chip(bg, R.string.style_colour, v -> pickColour(true));

        LinearLayout tRow = row(root, R.string.style_transparency, sliderRow());
        transparency = (Slider) tRow.getChildAt(0);
        transparencyValue = (TextView) tRow.getChildAt(1);
        transparency.setValueFrom(0);
        transparency.setValueTo(100);
        transparency.setStepSize(1);
        transparency.addOnChangeListener((s, value, fromUser) -> {
            if (!fromUser || syncing) return;
            item.bgAlpha = Math.round(255 * (100 - value) / 100f);
            changedStyle();
        });

        LinearLayout cRow = row(root, R.string.style_corners, sliderRow());
        corners = (Slider) cRow.getChildAt(0);
        cornersValue = (TextView) cRow.getChildAt(1);
        corners.setValueFrom(0);
        corners.setValueTo(40);
        corners.setStepSize(1);
        corners.addOnChangeListener((s, value, fromUser) -> {
            if (!fromUser || syncing) return;
            item.cornerDp = Math.round(value);
            changedStyle();
        });

        if (hasText) {
            ChipGroup text = row(root, R.string.style_text, chipGroup());
            textWhite = chip(text, R.string.style_white, v -> {
                item.textColor = null;
                changedStyle();
            });
            textBlack = chip(text, R.string.style_black, v -> {
                item.textColor = Color.BLACK;
                changedStyle();
            });
            textColour = chip(text, R.string.style_colour, v -> pickColour(false));
        }

        if (hasHeader) {
            ChipGroup title = row(root, R.string.style_title, chipGroup());
            titleShown = chip(title, R.string.style_shown, v -> {
                item.hideHeader = false;
                changedStyle();
            });
            titleHidden = chip(title, R.string.style_hidden, v -> {
                item.hideHeader = true;
                changedStyle();
            });
        }

        reset = new MaterialButton(activity, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        reset.setText(R.string.style_reset);
        reset.setOnClickListener(v -> {
            WidgetAction tap = WidgetAction.of(item, WidgetAction.K_TAP);
            WidgetAction longPress = WidgetAction.of(item, WidgetAction.K_LONG);
            item.resetStyle();
            item.settings.clear();
            changedStyle();
            // Shortcuts no longer used are unpinned.
            for (WidgetAction a : new WidgetAction[]{tap, longPress}) {
                if (a != null && a.isShortcut() && actions != null) actions.updatePins(a.pkg);
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.gravity = Gravity.END;
        root.addView(reset, rlp);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(root);
        sync();

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(scroll)
                .setOnDismissListener(d -> {
                    if (changed) onSave.run();
                })
                .show();
        place(dialog.getWindow());
        return dialog;
    }

    /** Beside the widget, so the preview stays visible, and without dimming. */
    private void place(Window w) {
        if (w == null) return;
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        int[] loc = new int[2];
        target.getLocationOnScreen(loc);
        boolean widgetOnLeft = loc[0] + target.getWidth() / 2 < dm.widthPixels / 2;
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.width = Math.min(dp(500), Math.round(dm.widthPixels * 0.48f));
        lp.gravity = (widgetOnLeft ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL;
        w.setAttributes(lp);
    }

    private void pickColour(boolean background) {
        sync(); // undo the chip's own toggle until a colour is picked
        int initial = background
                ? (item.bgColor != null ? item.bgColor : defaultBg) | 0xFF000000
                : (item.textColor != null ? item.textColor : Color.WHITE);
        new ColorPickerDialog(activity, background ? R.string.style_bg_colour_title : R.string.style_text_colour_title,
                initial, c -> {
            if (background) item.bgColor = c & 0xFFFFFF;
            else item.textColor = c | 0xFF000000;
            changedStyle();
        }).show();
    }

    /** Shows a change of the look or a setting on the dashboard right away. */
    private void changedStyle() {
        changed = true;
        WidgetStyler.apply(target, item);
        sync();
    }

    /** A setting at its default is not saved, so a later change of the default reaches it. */
    private void setSetting(WidgetSetting s, Object value) {
        if (value.equals(s.defaultObject())) item.settings.remove(s.key);
        else item.settings.put(s.key, value);
        changedStyle();
    }

    private Object settingValue(WidgetSetting s) {
        Object v = item.settings.get(s.key);
        return s.accepts(v) ? v : s.defaultObject();
    }

    private void settingRow(LinearLayout root, WidgetSetting s) {
        switch (s.type) {
            case WidgetSetting.TYPE_ON_OFF: {
                MaterialSwitch sw = new MaterialSwitch(activity);
                LinearLayout wrap = new LinearLayout(activity); // keeps the switch at its own size
                wrap.addView(sw, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
                row(root, s.label, wrap);
                sw.setOnCheckedChangeListener((b, on) -> {
                    if (!syncing) setSetting(s, on);
                });
                settingSyncs.add(() -> sw.setChecked((Boolean) settingValue(s)));
                break;
            }
            case WidgetSetting.TYPE_CHOICE: {
                ChipGroup g = row(root, s.label, chipGroup());
                g.setSingleLine(false); // wraps if the names don't fit in one line
                List<Chip> chips = new ArrayList<>();
                for (int i = 0; i < s.values.length; i++) {
                    String value = s.values[i];
                    chips.add(chip(g, s.names[i], v -> setSetting(s, value)));
                }
                settingSyncs.add(() -> {
                    Object cur = settingValue(s);
                    for (int i = 0; i < chips.size(); i++) chips.get(i).setChecked(s.values[i].equals(cur));
                });
                break;
            }
            case WidgetSetting.TYPE_SLIDER: {
                LinearLayout r = row(root, s.label, sliderRow());
                Slider sl = (Slider) r.getChildAt(0);
                TextView value = (TextView) r.getChildAt(1);
                sl.setValueFrom(s.min);
                sl.setValueTo(s.max);
                sl.setStepSize(s.step);
                sl.addOnChangeListener((x, v, fromUser) -> {
                    if (fromUser && !syncing) setSetting(s, Math.round(v));
                });
                settingSyncs.add(() -> {
                    int n = (Integer) settingValue(s);
                    // The slider only takes values on its steps.
                    int snapped = s.min + Math.round((n - s.min) / (float) s.step) * s.step;
                    sl.setValue(Math.max(s.min, Math.min(s.max, snapped)));
                    value.setText(s.format(n));
                });
                break;
            }
            case WidgetSetting.TYPE_APP: {
                ChipGroup g = row(root, s.label, chipGroup());
                Chip c = chip(g, "", v -> pickApp(s));
                settingSyncs.add(() -> {
                    String key = (String) settingValue(s);
                    AppEntry e = key.isEmpty() ? null : HeadstartApp.get().apps().find(key);
                    c.setChecked(false);
                    c.setText(e != null ? e.label : activity.getString(key.isEmpty()
                            ? R.string.setting_app_choose : R.string.app_not_installed));
                    if (e != null) {
                        // The chip's ripple draws its icon in software, which can't draw a hardware bitmap.
                        Bitmap icon = e.icon.getConfig() == Bitmap.Config.HARDWARE
                                ? e.icon.copy(Bitmap.Config.ARGB_8888, false) : e.icon;
                        c.setChipIcon(new BitmapDrawable(activity.getResources(), icon));
                        c.setChipIconVisible(true);
                    } else {
                        c.setChipIconVisible(false);
                    }
                });
                break;
            }
            default:
                break; // a type from a newer API: not shown
        }
    }

    /**
     * Tap or Long press: a chip with the action (app icon and name) or "None"; a tap on it opens the
     * action picker (None, an app, or one of its actions). The pick is saved right away.
     */
    /** @param noneName what happens while nothing is picked (the widget's own tap), null: nothing ("None") */
    private void actionRow(LinearLayout root, int label, String key, CharSequence noneName) {
        ChipGroup g = row(root, label, chipGroup());
        Chip c = chip(g, "", v -> {
            sync(); // undo the chip's own toggle
            actions.choose(WidgetAction.of(item, key), noneName, a -> {
                if (a == null) item.settings.remove(key);
                else item.settings.put(key, a.toValue());
                changedStyle();
            });
        });
        settingSyncs.add(() -> {
            WidgetAction a = WidgetAction.of(item, key);
            Drawable icon = a != null ? appIcon(a.pkg) : null;
            c.setChecked(false);
            c.setText(a == null ? (noneName != null ? noneName : activity.getString(R.string.action_none))
                    : icon == null ? activity.getString(R.string.app_not_installed) : a.label);
            c.setChipIcon(icon);
            c.setChipIconVisible(icon != null);
        });
    }

    /** The app's icon as a software bitmap (the chip's ripple can't draw hardware bitmaps); null if it is gone. */
    private Drawable appIcon(String pkg) {
        try {
            Drawable d = activity.getPackageManager().getApplicationIcon(pkg);
            int size = dp(36);
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, size, size);
            d.draw(new Canvas(b));
            return new BitmapDrawable(activity.getResources(), b);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** The app list of the drawer; the pick is saved right away. No title (the screen is low). */
    private void pickApp(WidgetSetting s) {
        sync(); // undo the chip's own toggle
        List<AppEntry> apps = HeadstartApp.get().apps().getApps();
        AppPickerAdapter a = new AppPickerAdapter(activity, apps);
        new MaterialAlertDialogBuilder(activity)
                .setAdapter(a, (d, which) -> setSetting(s, a.getItem(which).key))
                .show();
    }

    /** Controls follow the item. */
    private void sync() {
        syncing = true;
        for (Runnable r : settingSyncs) r.run();
        bgDefault.setChecked(item.bgColor == null);
        bgColour.setChecked(item.bgColor != null);
        bgColour.setChipIcon(swatch(item.bgColor != null ? item.bgColor | 0xFF000000 : null));
        int alpha = Color.alpha(item.style().backgroundColor(defaultBg));
        int t = Math.round((255 - alpha) * 100 / 255f);
        transparency.setValue(t);
        transparencyValue.setText(activity.getString(R.string.style_percent, t));
        int c = item.cornerDp >= 0 ? item.cornerDp : Math.round(defaultCorner);
        corners.setValue(Math.min(40, c));
        cornersValue.setText(activity.getString(R.string.style_dp, c));
        if (hasText) {
            Integer tc = item.textColor;
            textWhite.setChecked(tc == null || tc == Color.WHITE);
            textBlack.setChecked(tc != null && tc == Color.BLACK);
            boolean custom = tc != null && tc != Color.WHITE && tc != Color.BLACK;
            textColour.setChecked(custom);
            textColour.setChipIcon(swatch(custom ? tc : null));
        }
        if (hasHeader) {
            titleShown.setChecked(!item.hideHeader);
            titleHidden.setChecked(item.hideHeader);
        }
        reset.setEnabled(!item.style().isDefault() || !item.settings.isEmpty());
        syncing = false;
    }

    private GradientDrawable swatch(Integer color) {
        if (color == null) return null;
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        g.setStroke(dp(1), 0x80FFFFFF);
        return g;
    }

    private ChipGroup chipGroup() {
        ChipGroup g = new ChipGroup(activity);
        g.setChipSpacingHorizontal(dp(6));
        g.setSingleLine(true);
        return g;
    }

    private Chip chip(ChipGroup group, int text, View.OnClickListener click) {
        return chip(group, activity.getText(text), click);
    }

    private Chip chip(ChipGroup group, CharSequence text, View.OnClickListener click) {
        Chip c = new Chip(activity);
        c.setText(text);
        c.setCheckable(true);
        c.setCheckedIconVisible(false);
        c.setChipIconVisible(true);
        c.setChipIconSize(dp(18));
        c.setChipBackgroundColor(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{activity.getColor(R.color.accent) & 0x66FFFFFF, 0x00000000}));
        c.setOnClickListener(v -> {
            if (syncing) return;
            click.onClick(v);
            sync();
        });
        group.addView(c);
        return c;
    }

    private LinearLayout sliderRow() {
        LinearLayout l = new LinearLayout(activity);
        l.setGravity(Gravity.CENTER_VERTICAL);
        Slider s = new Slider(activity);
        s.setLabelBehavior(com.google.android.material.slider.LabelFormatter.LABEL_GONE);
        s.setTickVisible(false);
        l.addView(s, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView value = new TextView(activity);
        value.setGravity(Gravity.END);
        value.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        l.addView(value, new LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT));
        return l;
    }

    /** One line: a label of fixed width, then the control. */
    private <T extends View> T row(LinearLayout root, int label, T control) {
        return row(root, activity.getText(label), control);
    }

    private <T extends View> T row(LinearLayout root, CharSequence label, T control) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        TextView l = new TextView(activity);
        l.setText(label);
        l.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        row.addView(l, new LinearLayout.LayoutParams(dp(110), LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(control, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row);
        return control;
    }
}
