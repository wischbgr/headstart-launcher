package de.wischbgr.headstart.ziqi;

import android.content.Context;
import android.view.View;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import de.wischbgr.headstart.plugin.PluginApi;
import de.wischbgr.headstart.plugin.PluginWidget;
import de.wischbgr.headstart.plugin.WidgetPlugin;

/** Headstart loads this class (named in the manifest) and asks it for the widgets. */
public class ZiqiPlugin implements WidgetPlugin {

    @Override
    public int apiVersion() {
        return PluginApi.VERSION;
    }

    @Override
    public List<PluginWidget> widgets(Context c) {
        // Kinds are saved in Headstart's dashboard: keep them stable.
        return Arrays.asList(
                new Card("zq_radio", c.getString(R.string.builtin_radio), 280, 150, RadioWidgetView::new),
                new Card("zq_music", c.getString(R.string.builtin_music), 340, 150, MusicWidgetView::new),
                new Card("zq_bt_music", c.getString(R.string.builtin_bt_music), 340, 150, BtMusicWidgetView::new),
                new Card("zq_bt_phone", c.getString(R.string.builtin_bt_phone), 240, 90, BtPhoneWidgetView::new),
                new Card("zq_audio", c.getString(R.string.builtin_audio), 340, 150, AudioStackView::new),
                new Card("zq_tpms", c.getString(R.string.builtin_tpms), 260, 150, TpmsWidgetView::new));
    }

    private static final class Card implements PluginWidget {
        private final String kind;
        private final CharSequence label;
        private final int w, h;
        private final Function<Context, View> factory;

        Card(String kind, CharSequence label, int w, int h, Function<Context, View> factory) {
            this.kind = kind;
            this.label = label;
            this.w = w;
            this.h = h;
            this.factory = factory;
        }

        @Override
        public String kind() {
            return kind;
        }

        @Override
        public CharSequence label() {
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

        /** All cards need the ZiQi car service (only on ZiQi head units). */
        @Override
        public boolean isAvailable() {
            return CarLink.get().isAvailable();
        }
    }
}
