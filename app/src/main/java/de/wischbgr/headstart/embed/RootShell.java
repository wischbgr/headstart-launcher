package de.wischbgr.headstart.embed;

import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * One long-lived root shell ({@code su}) for the App window cards: starting apps on their hidden
 * screens and listing tasks. Root is needed because Android 10 lets only the system start other
 * apps' activities on a virtual display. Blocking: call from a background thread only.
 */
final class RootShell {

    private static final String TAG = "RootShell";
    private static final String END = "__HEADSTART_END__";

    private Process process;
    private OutputStream in;
    private BufferedReader out;

    /** Result of a command; null output means no root (su missing, denied or the shell died). */
    static final class Result {
        final String output;
        final int exit;

        Result(String output, int exit) {
            this.output = output;
            this.exit = exit;
        }

        boolean ok() {
            return output != null && exit == 0;
        }
    }

    /** Runs a shell command as root and returns its output (stdout and stderr). */
    synchronized Result run(String command) {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (process == null && !start()) return new Result(null, -1);
            try {
                in.write((command + " 2>&1; echo \"\n" + END + "$?\"\n").getBytes(StandardCharsets.UTF_8));
                in.flush();
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = out.readLine()) != null) {
                    if (line.startsWith(END)) {
                        int exit;
                        try {
                            exit = Integer.parseInt(line.substring(END.length()).trim());
                        } catch (NumberFormatException e) {
                            exit = -1;
                        }
                        return new Result(sb.toString(), exit);
                    }
                    sb.append(line).append('\n');
                }
                // EOF: su refused (APatch ends a denied su right away) or the shell died.
            } catch (IOException e) {
                Log.w(TAG, "root shell failed", e);
            }
            close();
        }
        return new Result(null, -1);
    }

    private boolean start() {
        try {
            process = new ProcessBuilder("su").redirectErrorStream(true).start();
            in = process.getOutputStream();
            out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            return true;
        } catch (IOException e) {
            process = null;
            return false; // no su at all
        }
    }

    synchronized void close() {
        if (process != null) process.destroy();
        process = null;
        in = null;
        out = null;
    }
}
