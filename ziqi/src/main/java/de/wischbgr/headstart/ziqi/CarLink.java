package de.wischbgr.headstart.ziqi;

import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Minimal client for the head unit's vendor car service ("car", {@code android.car.server.ICarService}
 * of the ZiQi firmware): the same channel the stock launcher uses for radio, Bluetooth and media
 * state. Spoken over raw binder transactions with the codes of the vendor AIDL, so no vendor code
 * is needed.
 *
 * <p>Data is a key/value store: {@link #get} reads a value, listeners get changes of the keys
 * they asked for ("callback.dm.data_changed"). Requests ({@link #requestSync}, {@link #requestOneway})
 * are named commands with a Bundle argument.
 *
 * <p>Only reachable where SELinux lets apps look up the "car" service (permissive on the
 * ZQ9109S units). Everything is a no-op returning defaults when it isn't available. Main thread
 * only; callbacks are delivered on the main thread.
 */
public final class CarLink {

    private static final String TAG = "CarLink";
    private static final String SERVICE_DESC = "android.car.server.ICarService";
    private static final String CALLBACK_DESC = "android.car.server.ICarCallback";
    private static final int TX_REGISTER = 1;
    private static final int TX_UNREGISTER = 2;
    private static final int TX_REQUEST_SYNC = 5;
    private static final int TX_REQUEST_ONEWAY = 6;
    private static final int CB_SYNC = 3;
    private static final int CB_ONEWAY = 4;

    /** Value types of the vendor data manager (ordinals of its DataType enum). */
    public static final int TYPE_INT = 2;
    public static final int TYPE_STRING = 6;
    public static final int TYPE_BUNDLE = 7;
    public static final int TYPE_STRING_ARRAY = 15;

    private static final String REQ_GET_VALUE = "request.dm.get_value";
    private static final String CB_DATA_CHANGED = "callback.dm.data_changed";

    public interface Listener {
        /** A value changed (also called once with the current value right after adding). */
        void onCarData(String key, Object value);
    }

    private static CarLink instance;

    public static CarLink get() {
        if (instance == null) instance = new CarLink();
        return instance;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Listener, Map<String, Integer>> listeners = new LinkedHashMap<>();
    private final Map<String, Object> values = new HashMap<>();
    private final CallbackBinder callback = new CallbackBinder();
    private IBinder service;
    private boolean registered;
    private boolean lookupFailed;
    private final IBinder.DeathRecipient death = () -> main.post(() -> {
        Log.w(TAG, "car service died");
        service = null;
        registered = false;
        values.clear();
        if (!listeners.isEmpty()) main.postDelayed(this::reconnect, 2000);
    });

    private CarLink() {
    }

    /** True if the car service could be reached. */
    public boolean isAvailable() {
        return connect();
    }

    /**
     * Adds a listener for the given keys (pairs of key and TYPE_*), delivers their current values
     * and keeps it informed of changes until {@link #removeListener}.
     */
    public void addListener(Listener l, Object... keyTypePairs) {
        Map<String, Integer> keys = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyTypePairs.length; i += 2) {
            keys.put((String) keyTypePairs[i], (Integer) keyTypePairs[i + 1]);
        }
        listeners.put(l, keys);
        if (!connect()) return;
        updateRegistration();
        for (Map.Entry<String, Integer> e : keys.entrySet()) {
            l.onCarData(e.getKey(), get(e.getKey(), e.getValue()));
        }
    }

    public void removeListener(Listener l) {
        if (listeners.remove(l) == null) return;
        if (listeners.isEmpty()) {
            unregister();
        } else {
            updateRegistration();
        }
    }

    /** Current value of a key (cached while someone listens to it), or null. */
    public Object get(String key, int type) {
        if (values.containsKey(key)) return values.get(key);
        if (!connect()) return null;
        Bundle b = new Bundle();
        b.putString("key", key);
        b.putInt("type", type);
        requestSync(REQ_GET_VALUE, b);
        Object v = b.get("value");
        if (isListened(key)) values.put(key, v);
        return v;
    }

    public int getInt(String key, int def) {
        Object v = get(key, TYPE_INT);
        return v instanceof Integer ? (Integer) v : def;
    }

    /** Runs a named request and waits for it; the bundle is filled with the reply. */
    public int requestSync(String name, Bundle args) {
        if (!connect()) return 0;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SERVICE_DESC);
            data.writeString(name);
            data.writeInt(0);
            data.writeInt(0);
            data.writeString(null);
            writeBundle(data, args);
            data.writeInt(0);
            service.transact(TX_REQUEST_SYNC, data, reply, 0);
            reply.readException();
            int result = reply.readInt();
            if (reply.readInt() != 0 && args != null) args.readFromParcel(reply);
            return result;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "requestSync " + name + " failed", e);
            return 0;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** Fires a named request without waiting. */
    public void requestOneway(String name, Bundle args) {
        if (!connect()) return;
        Parcel data = Parcel.obtain();
        try {
            data.writeInterfaceToken(SERVICE_DESC);
            data.writeString(name);
            data.writeInt(0);
            data.writeInt(0);
            data.writeString(null);
            writeBundle(data, args);
            data.writeInt(0);
            service.transact(TX_REQUEST_ONEWAY, data, null, IBinder.FLAG_ONEWAY);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "requestOneway " + name + " failed", e);
        } finally {
            data.recycle();
        }
    }

    // ------------------------------------------------------------------ connection

    private boolean connect() {
        if (service != null) return true;
        if (lookupFailed) return false;
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "car");
            if (b == null || !SERVICE_DESC.equals(b.getInterfaceDescriptor())) {
                Log.i(TAG, "no vendor car service here");
                lookupFailed = true;
                return false;
            }
            b.linkToDeath(death, 0);
            service = b;
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "car service lookup failed", t);
            lookupFailed = true;
            return false;
        }
    }

    private void reconnect() {
        lookupFailed = false;
        if (listeners.isEmpty() || !connect()) return;
        updateRegistration();
        // Fresh values for everyone.
        for (Map.Entry<Listener, Map<String, Integer>> e : new LinkedHashMap<>(listeners).entrySet()) {
            for (Map.Entry<String, Integer> k : e.getValue().entrySet()) {
                e.getKey().onCarData(k.getKey(), get(k.getKey(), k.getValue()));
            }
        }
    }

    private boolean isListened(String key) {
        for (Map<String, Integer> keys : listeners.values()) if (keys.containsKey(key)) return true;
        return false;
    }

    /** (Re)registers the callback with the union of all listened keys. */
    private void updateRegistration() {
        Set<String> all = new LinkedHashSet<>();
        for (Map<String, Integer> keys : listeners.values()) all.addAll(keys.keySet());
        values.keySet().retainAll(all);
        if (registered) unregister();
        Bundle b = new Bundle();
        b.putString("package_name", "de.wischbgr.headstart");
        b.putString("name", "Headstart");
        b.putStringArray("key_filter", all.toArray(new String[0]));
        b.putInt("version", 2);
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SERVICE_DESC);
            writeBundle(data, b);
            data.writeStrongBinder(callback);
            service.transact(TX_REGISTER, data, reply, 0);
            reply.readException();
            registered = reply.readInt() != 0;
            if (!registered) Log.w(TAG, "registerCallback refused");
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "registerCallback failed", e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private void unregister() {
        if (!registered || service == null) return;
        registered = false;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SERVICE_DESC);
            data.writeStrongBinder(callback);
            service.transact(TX_UNREGISTER, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "unregisterCallback failed", e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static void writeBundle(Parcel p, Bundle b) {
        if (b == null) {
            p.writeInt(0);
        } else {
            p.writeInt(1);
            b.writeToParcel(p, 0);
        }
    }

    private void dispatch(String name, Bundle b) {
        if (!CB_DATA_CHANGED.equals(name) || b == null) return;
        String key = b.getString("key");
        Object value = b.get("value");
        if (key == null) return;
        main.post(() -> {
            if (isListened(key)) values.put(key, value);
            for (Map.Entry<Listener, Map<String, Integer>> e : new LinkedHashMap<>(listeners).entrySet()) {
                if (e.getValue().containsKey(key) && listeners.containsKey(e.getKey())) {
                    e.getKey().onCarData(key, value);
                }
            }
        });
    }

    /** Our side of ICarCallback: only the two named-callback transactions are used. */
    private final class CallbackBinder extends Binder {
        CallbackBinder() {
            attachInterface(null, CALLBACK_DESC);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == CB_SYNC || code == CB_ONEWAY) {
                data.enforceInterface(CALLBACK_DESC);
                String name = data.readString();
                data.readInt();
                data.readInt();
                data.readString();
                Bundle b = data.readInt() != 0 ? Bundle.CREATOR.createFromParcel(data) : null;
                data.readInt();
                try {
                    dispatch(name, b);
                } catch (RuntimeException e) {
                    Log.w(TAG, "callback " + name + " failed", e);
                }
                if (code == CB_SYNC && reply != null) {
                    reply.writeNoException();
                    reply.writeInt(0);
                    writeBundle(reply, b);
                }
                return true;
            }
            if (code == 1) { // deprecated onCarCallback(int, int, Bundle), oneway: ignore
                return true;
            }
            if (code == 2 && reply != null) { // deprecated onCarGetClientData
                reply.writeNoException();
                reply.writeInt(0);
                reply.writeInt(0);
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    }
}
