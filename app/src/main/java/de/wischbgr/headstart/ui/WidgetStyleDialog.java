package de.wischbgr.headstart.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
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
import com.google.android.material.slider.Slider;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.model.DashboardItem;
import de.wischbgr.headstart.settings.ColorPickerDialog;

/**
 * Look of one dashboard widget, like the settings of Device Info's widgets: background (default
 * or a colour), transparency, corner radius and text colour. Every change is shown on the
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
    public WidgetStyleDialog(Activity activity, DashboardItem item, View target, Runnable onSave) {
        this.activity = activity;
        this.item = item;
        this.target = target;
        this.onSave = onSave;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.defaultBg = WidgetStyler.defaultBackground(target);
        this.defaultCorner = WidgetStyler.defaultCornerDp(target);
        this.hasText = WidgetStyler.hasText(target);
        this.hasHeader = WidgetStyler.hasHeader(target);
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    public AlertDialog show() {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(16), dp(4));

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
            item.resetStyle();
            changedStyle();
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

    private void changedStyle() {
        changed = true;
        WidgetStyler.apply(target, item);
        sync();
    }

    /** Controls follow the item. */
    private void sync() {
        syncing = true;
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
        reset.setEnabled(!item.style().isDefault());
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
        l.addView(value, new LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT));
        return l;
    }

    /** One line: a label of fixed width, then the control. */
    private <T extends View> T row(LinearLayout root, int label, T control) {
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
