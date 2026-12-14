package de.wischbgr.headstart.settings;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Locale;
import java.util.function.IntConsumer;

import de.wischbgr.headstart.R;

/**
 * Colour picker for the solid background: preset swatches, hue/saturation/brightness sliders and
 * a hex field. Laid out in two columns, because the screen is wide and only ~400 dp tall.
 */
public final class ColorPickerDialog {

    private static final int[] SWATCHES = {
            0xFF000000, 0xFF101820, 0xFF1B2631, 0xFF263238, 0xFF37474F, 0xFF424242,
            0xFF0D47A1, 0xFF1565C0, 0xFF00695C, 0xFF2E7D32, 0xFF4A148C, 0xFF6A1B9A,
            0xFFB71C1C, 0xFFE65100, 0xFFF9A825, 0xFF3E2723, 0xFF880E4F, 0xFF006064,
    };

    private final Context context;
    private final IntConsumer onPicked;
    private final int titleRes;
    private final float[] hsv = new float[3];
    private final float density;
    private View preview;
    private SeekBar hue, sat, val;
    private EditText hex;
    private boolean updating;

    public ColorPickerDialog(Context context, int initial, IntConsumer onPicked) {
        this(context, R.string.bg_color, initial, onPicked);
    }

    public ColorPickerDialog(Context context, int titleRes, int initial, IntConsumer onPicked) {
        this.titleRes = titleRes;
        this.context = context;
        this.onPicked = onPicked;
        this.density = context.getResources().getDisplayMetrics().density;
        Color.colorToHSV(initial, hsv);
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    public void show() {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(24), dp(12), dp(24), dp(4));

        // Left column: preview + hex
        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        preview = new View(context);
        left.addView(preview, new LinearLayout.LayoutParams(dp(120), dp(84)));
        hex = new EditText(context);
        hex.setSingleLine(true);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        hex.setGravity(Gravity.CENTER);
        left.addView(hex, new LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(left);

        // Right column: swatches + sliders
        LinearLayout right = new LinearLayout(context);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(20), 0, 0, 0);
        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(9);
        for (int c : SWATCHES) {
            View s = new View(context);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(c);
            g.setStroke(dp(1), 0x66FFFFFF);
            s.setBackground(g);
            s.setOnClickListener(v -> setColor(c, true));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = dp(30);
            lp.height = dp(30);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            grid.addView(s, lp);
        }
        right.addView(grid);
        hue = slider(right, R.string.color_hue, 360);
        sat = slider(right, R.string.color_saturation, 100);
        val = slider(right, R.string.color_brightness, 100);
        root.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        hex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (updating) return;
                String t = s.toString().trim();
                if (!t.startsWith("#")) t = "#" + t;
                if (t.length() != 7) return;
                try {
                    setColor(Color.parseColor(t), false);
                } catch (IllegalArgumentException ignored) {
                    // incomplete input
                }
            }
        });
        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                hsv[0] = hue.getProgress();
                hsv[1] = sat.getProgress() / 100f;
                hsv[2] = val.getProgress() / 100f;
                refresh(true);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        hue.setOnSeekBarChangeListener(l);
        sat.setOnSeekBarChangeListener(l);
        val.setOnSeekBarChangeListener(l);
        refresh(true);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(root);
        new MaterialAlertDialogBuilder(context)
                .setTitle(titleRes)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, (d, w) -> onPicked.accept(currentColor()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private SeekBar slider(LinearLayout parent, int labelRes, int max) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(context);
        label.setText(labelRes);
        row.addView(label, new LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.WRAP_CONTENT));
        SeekBar sb = new SeekBar(context);
        sb.setMax(max);
        row.addView(sb, new LinearLayout.LayoutParams(0, dp(36), 1));
        parent.addView(row);
        return sb;
    }

    private int currentColor() {
        return Color.HSVToColor(hsv);
    }

    private void setColor(int color, boolean updateHex) {
        Color.colorToHSV(color, hsv);
        refresh(updateHex);
    }

    private void refresh(boolean updateHex) {
        int c = currentColor();
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(8));
        g.setColor(c);
        g.setStroke(dp(1), 0x66FFFFFF);
        preview.setBackground(g);
        hue.setProgress(Math.round(hsv[0]));
        sat.setProgress(Math.round(hsv[1] * 100));
        val.setProgress(Math.round(hsv[2] * 100));
        if (updateHex) {
            updating = true;
            hex.setText(String.format(Locale.US, "#%06X", c & 0xFFFFFF));
            updating = false;
        }
    }
}
