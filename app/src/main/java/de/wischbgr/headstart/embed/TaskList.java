package de.wischbgr.headstart.embed;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The tasks on all screens, parsed from {@code cmd activity stack list} (Android 10). */
final class TaskList {

    static final class Task {
        final int stackId;
        final int displayId;
        final int taskId;
        /** Package of the task's first activity. */
        final String basePackage;
        /** Package of its top activity (may differ, e.g. a share sheet), or null. */
        final String topPackage;

        Task(int stackId, int displayId, int taskId, String basePackage, String topPackage) {
            this.stackId = stackId;
            this.displayId = displayId;
            this.taskId = taskId;
            this.basePackage = basePackage;
            this.topPackage = topPackage;
        }

        boolean belongsTo(String pkg) {
            return pkg.equals(basePackage) || pkg.equals(topPackage);
        }
    }

    static final TaskList EMPTY = new TaskList(Collections.emptyList());

    private static final Pattern STACK = Pattern.compile("^Stack id=(\\d+) .*?displayId=(\\d+)");
    private static final Pattern TASK = Pattern.compile("^\\s+taskId=(\\d+): ([^/\\s]+)/");
    private static final Pattern TOP = Pattern.compile("topActivity=ComponentInfo\\{([^/}]+)/");

    /** Top to bottom per screen, as Android lists them. */
    final List<Task> tasks;

    private TaskList(List<Task> tasks) {
        this.tasks = tasks;
    }

    static TaskList parse(String output) {
        List<Task> list = new ArrayList<>();
        int stack = -1, display = -1;
        for (String line : output.split("\n")) {
            Matcher m = STACK.matcher(line);
            if (m.find()) {
                stack = Integer.parseInt(m.group(1));
                display = Integer.parseInt(m.group(2));
                continue;
            }
            m = TASK.matcher(line);
            if (m.find() && stack >= 0) {
                Matcher top = TOP.matcher(line);
                list.add(new Task(stack, display, Integer.parseInt(m.group(1)), m.group(2),
                        top.find() ? top.group(1) : null));
            }
        }
        return new TaskList(Collections.unmodifiableList(list));
    }

    /** The app's topmost task on this screen, or null. */
    Task on(int displayId, String pkg) {
        for (Task t : tasks) if (t.displayId == displayId && t.belongsTo(pkg)) return t;
        return null;
    }

    /** The app's topmost task on any other screen, or null. */
    Task elsewhere(int displayId, String pkg) {
        for (Task t : tasks) if (t.displayId != displayId && t.belongsTo(pkg)) return t;
        return null;
    }
}
