package com.wizardg.modmodifications;

import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.rhino.Context;
import java.util.Map;

// What scripts get in `ModModifications.on(id, event => ...)`
public final class HookKubeEvent implements KubeEvent {
    public final String id;
    // The object the modified method belongs to, or null if it's static
    public final Object self;
    // Values passed to the method, or to the inner call for call hooks. Assign to an entry to change it
    public final Object[] args;
    // Call, afterCall and field hooks: values passed to the surrounding method
    public final Object[] methodArgs;
    // Call and afterCall hooks: the object the inner call is made on. Field hooks: the object holding the field
    public final Object target;
    // The method's return value, the inner call's (afterCall), the field's (readField, writeField) or the fixed value (constant). Assign to change it
    public Object result;

    // The first value scripts must not get, or null
    Object dangerousValue() {
        for (Object value : new Object[]{self, target, result, args, methodArgs}) {
            Object dangerous = ScriptGuard.findDangerous(value);
            if (dangerous != null) return dangerous;
        }

        return null;
    }

    HookKubeEvent(String id, Object self, Object[] args, Object[] methodArgs, Object target, Object result) {
        this.id = id;
        this.self = self;
        this.args = args;
        this.methodArgs = methodArgs;
        this.target = target;
        this.result = result;
    }

    // Reaches private fields and methods, e.g. event.access(event.self).get('storedPower')
    public PrivateAccess access(Context cx, Object object) {
        return new PrivateAccess(cx, object);
    }

    // Values scripts keep for an object, e.g. event.data(event.self).ticks = 1
    public Map<String, Object> data(Object object) {
        return ExtraData.of(object);
    }
}
