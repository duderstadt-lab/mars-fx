/*-
 * #%L
 * JavaFX GUI for processing single-molecule TIRF and FMT data in the Structure and Dynamics of Molecular Machines research group.
 * %%
 * Copyright (C) 2018 - 2026 Karl Duderstadt
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package de.mpg.biochem.mars.fx.dialogs.s3.explorer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which cards of a list are selected, following the usual conventions: a click
 * selects one, shift selects the range from the last clicked card, and command,
 * control or option adds or removes single cards.
 *
 * @param <T> what a card stands for
 */
final class CardSelection<T> {

    private final Set<T> items = new LinkedHashSet<>();
    private T anchor; // where a range starts: the card last clicked without shift

    /**
     * Apply a click.
     *
     * @param item the clicked item
     * @param shown all items currently shown, in card order
     * @param range shift is down
     * @param toggle command, control or option is down
     */
    void click(T item, List<T> shown, boolean range, boolean toggle) {
        // Never build on something that can't be seen anymore.
        retain(shown);
        if (range && anchor != null) {
            int a = shown.indexOf(anchor);
            int b = shown.indexOf(item);
            if (!toggle) items.clear();
            items.addAll(shown.subList(Math.min(a, b), Math.max(a, b) + 1));
            return;
        }
        if (toggle && !range) {
            if (!items.remove(item)) items.add(item);
        }
        else {
            if (!toggle) items.clear();
            items.add(item);
        }
        anchor = item;
    }

    void selectAll(List<T> shown) {
        items.clear();
        items.addAll(shown);
        if (!items.contains(anchor)) anchor = shown.isEmpty() ? null : shown.get(0);
    }

    /** Drop everything that isn't shown anymore. */
    void retain(Collection<T> shown) {
        Set<T> visible = new LinkedHashSet<>(shown);
        items.retainAll(visible);
        if (!visible.contains(anchor)) anchor = null;
    }

    boolean contains(T item) { return items.contains(item); }

    int size() { return items.size(); }

    /** The selected item if exactly one is selected, otherwise null. */
    T single() { return items.size() == 1 ? items.iterator().next() : null; }

    /** The selected items among the shown ones, in card order. */
    List<T> in(List<T> shown) {
        if (items.isEmpty()) return Collections.emptyList();
        List<T> result = new ArrayList<>();
        for (T t : shown) if (items.contains(t)) result.add(t);
        return result;
    }
}
