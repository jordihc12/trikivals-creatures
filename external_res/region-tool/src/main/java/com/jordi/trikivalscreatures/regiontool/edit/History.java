package com.jordi.trikivalscreatures.regiontool.edit;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Undo / redo. Commands are pushed after they were applied (a brush stroke is applied chunk by chunk while the
 * mouse moves, then pushed once as one step).
 */
public final class History {

    /** One undoable change. */
    public interface Command {
        void undo();

        void redo();
    }

    private static final int LIMIT = 500;
    private final Deque<Command> done = new ArrayDeque<>();
    private final Deque<Command> undone = new ArrayDeque<>();

    public void push(Command c) {
        done.push(c);
        undone.clear();
        while (done.size() > LIMIT) done.removeLast();
    }

    public boolean canUndo() {
        return !done.isEmpty();
    }

    public boolean canRedo() {
        return !undone.isEmpty();
    }

    public void undo() {
        if (done.isEmpty()) return;
        Command c = done.pop();
        c.undo();
        undone.push(c);
    }

    public void redo() {
        if (undone.isEmpty()) return;
        Command c = undone.pop();
        c.redo();
        done.push(c);
    }

    public void clear() {
        done.clear();
        undone.clear();
    }
}
