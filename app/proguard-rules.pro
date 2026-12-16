# Custom views are referenced from XML layouts and kept by aapt-generated rules.

# Widget plugins (separate APKs) are compiled against the plugin API and load it from here.
-keep class de.wischbgr.headstart.plugin.** { *; }

# The App window root helper is started by name with app_process.
-keep class de.wischbgr.headstart.embed.Helper { public static void main(java.lang.String[]); }
