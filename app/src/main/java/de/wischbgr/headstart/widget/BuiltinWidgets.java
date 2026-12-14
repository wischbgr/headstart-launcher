package de.wischbgr.headstart.widget;

import android.content.Context;
import android.view.View;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.car.CarLink;
import de.wischbgr.headstart.widget.car.BtMusicWidgetView;
import de.wischbgr.headstart.widget.car.BtPhoneWidgetView;
import de.wischbgr.headstart.widget.car.GpsWidgetView;
import de.wischbgr.headstart.widget.car.MusicWidgetView;
import de.wischbgr.headstart.widget.car.RadioWidgetView;
import de.wischbgr.headstart.widget.car.TpmsWidgetView;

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
            },
            // Head unit widgets (ZQ9109S firmware), replacing the stock launcher's cards.
            new Simple("zq_radio", R.string.builtin_radio, 280, 150, true, RadioWidgetView::new),
            new Simple("zq_music", R.string.builtin_music, 340, 150, true, MusicWidgetView::new),
            new Simple("zq_bt_music", R.string.builtin_bt_music, 340, 150, true, BtMusicWidgetView::new),
            new Simple("zq_bt_phone", R.string.builtin_bt_phone, 240, 90, true, BtPhoneWidgetView::new),
            new Simple("zq_gps", R.string.builtin_gps, 240, 110, false, GpsWidgetView::new),
            new Simple("zq_tpms", R.string.builtin_tpms, 260, 150, true, TpmsWidgetView::new)
    ));

    /** A built-in widget described by its values; carService ones are offered only where it exists. */
    private static final class Simple implements BuiltinWidget {
        private final String kind;
        private final int label;
        private final int w, h;
        private final boolean needsCarService;
        private final Function<Context, View> factory;

        Simple(String kind, int label, int w, int h, boolean needsCarService, Function<Context, View> factory) {
            this.kind = kind;
            this.label = label;
            this.w = w;
            this.h = h;
            this.needsCarService = needsCarService;
            this.factory = factory;
        }

        @Override
        public String kind() {
            return kind;
        }

        @Override
        public int labelRes() {
            return label;
        }

        @Override
        public int defaultWidthDp() {
            return w;
        }

        @Override
        public int defaultHeightDp() {
            return h;
        }

        @Override
        public View createView(Context context) {
            return factory.apply(context);
        }

        @Override
        public boolean isAvailable(Context context) {
            return !needsCarService || CarLink.get().isAvailable();
        }
    }

    private BuiltinWidgets() {
    }

    public static BuiltinWidget find(String kind) {
        if (kind == null) return null;
        for (BuiltinWidget w : ALL) if (w.kind().equals(kind)) return w;
        return null;
    }
}
