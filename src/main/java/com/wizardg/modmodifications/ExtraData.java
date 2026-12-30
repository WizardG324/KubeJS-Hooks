package com.wizardg.modmodifications;

import com.google.common.collect.MapMaker;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

// Values scripts keep for an object, forgotten when the game drops the object or the world closes
final class ExtraData {
    // Weak keys also compare by identity, so equal objects don't share values
    private static final Map<Object, Map<String, Object>> DATA = new MapMaker().weakKeys().makeMap();

    private ExtraData() {
    }

    static Map<String, Object> of(Object object) {
        if (object == null) throw new IllegalArgumentException("Can't keep data for null (static methods have no event.self)");

        // Scripts get a new copy of these each time, so the values would be lost
        if (object instanceof CharSequence || object instanceof Number || object instanceof Boolean) {
            throw new IllegalArgumentException("Can't keep data for text, numbers or true/false, only for objects");
        }

        return DATA.computeIfAbsent(object, k -> Collections.synchronizedMap(new HashMap<>()));
    }

    static void clear() {
        DATA.clear();
    }
}
