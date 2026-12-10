package com.buildplanner;

import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Keeps at most one window of a kind open: asking again brings the open one forward instead of stacking another. */
final class OneWindow<T>
{
    private final Predicate<T> stillOpen;
    private final Consumer<T> bringForward;
    private T current;

    OneWindow(Predicate<T> stillOpen, Consumer<T> bringForward) { this.stillOpen = stillOpen; this.bringForward = bringForward; }

    /** Returns true if a new window was made, false if the open one was brought forward. */
    boolean open(Supplier<T> make)
    {
        if (current != null && stillOpen.test(current)) { bringForward.accept(current); return false; }
        current = make.get();
        return true;
    }
}
