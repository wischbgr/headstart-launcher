package de.wischbgr.headstart.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;

import java.util.concurrent.ConcurrentHashMap;

/**
 * LayoutInflater for widget layouts. Bare view tags ("View", "ViewStub", "FrameLayout") are
 * resolved like PhoneLayoutInflater does, by trying package prefixes, but the prefix that worked
 * is remembered. RemoteViews inflate in the widget app's context, so every failed guess
 * (android.widget.View, android.webkit.View, ...) is a ClassNotFoundException from that app's
 * class loader, which searches its whole (for Spotify: very large) APK. That was about a third of
 * Spotify's inflation time. Also has no AppCompat factory (see {@link WidgetContext}).
 */
final class WidgetInflater extends LayoutInflater {

    private static final String[] PREFIXES = {"android.widget.", "android.view.", "android.webkit.", "android.app."};
    /** Tag name -> package prefix that worked. Shared by all widgets. */
    private static final ConcurrentHashMap<String, String> PREFIX_FOR = new ConcurrentHashMap<>();

    WidgetInflater(Context context) {
        super(context);
    }

    private WidgetInflater(LayoutInflater original, Context newContext) {
        super(original, newContext);
    }

    @Override
    public LayoutInflater cloneInContext(Context newContext) {
        return new WidgetInflater(this, newContext);
    }

    @Override
    protected View onCreateView(String name, AttributeSet attrs) throws ClassNotFoundException {
        String known = PREFIX_FOR.get(name);
        if (known != null) {
            View v = createView(name, known, attrs);
            if (v != null) return v;
        }
        for (String prefix : PREFIXES) {
            try {
                View v = createView(name, prefix, attrs);
                if (v != null) {
                    PREFIX_FOR.put(name, prefix);
                    return v;
                }
            } catch (ClassNotFoundException ignored) {
                // try the next package
            }
        }
        return super.onCreateView(name, attrs);
    }
}
