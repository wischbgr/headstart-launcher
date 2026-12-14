package de.wischbgr.headstart.widget;

import android.content.Context;
import android.view.View;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import de.wischbgr.headstart.R;

/** Registry of built-in widgets. */
public final class BuiltinWidgets {

    public static final List<BuiltinWidget> ALL = Collections.unmodifiableList(Arrays.asList(
            new BuiltinWidget() {
                @Override
                public String kind() {
                    return "clock";
                }

                @Override
                public int labelRes() {
                    return R.string.builtin_clock;
                }

                @Override
                public int defaultWidthDp() {
                    return 300;
                }

                @Override
                public int defaultHeightDp() {
                    return 130;
                }

                @Override
                public View createView(Context context) {
                    return new ClockWidgetView(context);
                }
            }
    ));

    private BuiltinWidgets() {
    }

    public static BuiltinWidget find(String kind) {
        if (kind == null) return null;
        for (BuiltinWidget w : ALL) if (w.kind().equals(kind)) return w;
        return null;
    }
}
