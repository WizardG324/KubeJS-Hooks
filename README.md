# KubeJS Hooks

Change how other mods behave from KubeJS scripts, on NeoForge.

| Minecraft | KubeJS | Code |
|---|---|---|
| 1.21.1 | 7 | `master` (this branch) |
| 26.1.2 | 8 | `26.1.2` branch (in progress) |

This README covers both versions, and `examples/` has a folder for each.

There are two halves:

1. **`kubejs/mod_modifications/*.js`** says *where* to hook in. It's read while the game launches, so changes need a **full restart**.
2. **`ModModifications.on(...)`** in your normal scripts says *what* to do. In server scripts, changes only need **`/reload`**.

[`examples/1.21.1`](examples/1.21.1) and [`examples/26.1.2`](examples/26.1.2) have working examples. Open the one for your Minecraft version, then copy the files with the same name from each folder inside it:

- `unbreakable_tools`: tools never take damage and say Unbreakable in their tooltip. Needs no other mods.
- `ae2` and `ae2_condenser`: custom values for items and fluids in AE2's Matter Condenser. AE2 changed this code, so the scripts differ between versions.
- `ae2_new_mode`: a new condenser mode that makes nether stars.

## Where to hook in

```js
ModModifications.modify('some.mod.ClassName', cls => {
    cls.method('doThing').before('my_hook')
    cls.method('getThing').after('my_other_hook')
    cls.method('doThing').call('helper', 'my_call_hook')
    cls.method('doThing').afterCall('helper', 'my_result_hook')
    cls.method('doThing').readField('maxPower', 'my_read_hook')
    cls.method('doThing').writeField('power', 'my_write_hook')
    cls.method('doThing').constant(256, 'my_constant_hook')
    cls.method('<init>').replace(1000, 5000)
})
```

| Hook | Runs | Can |
|---|---|---|
| `before(id)` | before the method | change `event.args`, or `event.cancel(value)` to skip it |
| `after(id)` | when the method returns (not if a `before` hook cancelled it) | change `event.result` |
| `afterCall(name, id)` | just after that call returns (not if a `call` hook skipped it) | change `event.result` |
| `readField(name, id)` | when the method reads that field | change `event.result`, the value it gets. The field itself stays the same |
| `writeField(name, id)` | just before the method sets that field | change `event.result`, the new value |
| `constant(value, id)` | when the method uses that fixed number or text | change `event.result` |
| `replace(value, new)` | at launch, no event needed | swap a fixed number or text; the only one that works in constructors (`<init>`) and static setup (`<clinit>`) |
| `call(name, id)` | just before the method calls `name` | change that call's `event.args`, or `event.cancel(value)` to skip it |

- `call`, `afterCall`, `readField`, `writeField`, `constant` and `replace` affect every match in the method. Add `.at(2)` straight after one to change only the 2nd match: `cls.method('fill').replace(1000, 500).at(2)`. `find` shows how many there are, like `1000 (x3)`.
- Field hooks only cover the method you pick. To change a field everywhere, hook each method that uses it.
- A field that's `static final` with a fixed number or text is built into the methods using it, so use `constant` or `replace` for those.
- Use `$` for a class inside a class: `Outer$Inner`.
- A plain name matches every method with that name. Add the descriptor to pick one: `'fill(II)V'`.

## Adding a value to an enum

Many mods keep fixed lists, such as a machine's modes, in an enum. `addEnumValue` adds one to the end:

```js
ModModifications.modify('some.mod.MachineMode', cls => {
    cls.addEnumValue('TURBO')
    cls.addEnumValue('SLOW', 20, 'slow')
})
```

- Anything after the name goes to the enum's constructor: numbers, text, `true`/`false` or `null`. `find` shows an enum's values and what its constructors (`<init>`) take, after the name and number Java adds itself.
- In normal scripts, use it like any other value: `Java.loadClass('some.mod.MachineMode').TURBO`.
- The new value does nothing by itself. Use hooks to give it a result, icon or name, as in the `ae2_new_mode` example.
- The server and all players need the same scripts, because games often send enum values as their place in the list.
- Removing a value later can reset or break anything saved with it.
- Some mods can't handle a value they don't know, and may crash when they reach it. Try it in a test world first.
- Enums where every value has its own code can't be extended.

## What to do

```js
ModModifications.on('my_hook', event => {
    event.args[0] = event.args[0] * 2
})
```

`event.self` is the object the method belongs to. `call`, `afterCall` and field hooks also have `event.methodArgs` (the surrounding method's values) and `event.target` (what the call is made on, or the object holding the field).

### Private fields and methods

```js
const machine = event.access(event.self)
machine.set('storedPower', machine.get('storedPower') + 100)
machine.call('setStoredPower', 50)
```

`event.access(...)` works on any object. Pass a class from `Java.loadClass` to reach static fields and methods.

### Remembering values

`event.data(object)` keeps your own values for an object, such as a counter for each machine:

```js
ModModifications.on('my_tick', event => {
    const data = event.data(event.self)
    data.ticks = (data.ticks || 0) + 1
})
```

- Every hook on the same side sees the same values, and they survive `/reload`.
- They aren't saved. They're gone once the machine or entity unloads or the world closes.
- They belong to that exact object. Item stacks are copied all the time, so values kept for one get lost.
- Static methods have no `event.self`. Use a class from `Java.loadClass` instead.

## Commands

They need operator permission (cheats on).

- `/modmodifications find <name>` searches mod classes by part of their name, then lists the fields and methods. `Class#method` goes straight to a method.
  - Long lists are split into pages. Click `[next]`, or put the page number at the end, like `ItemStack 2`.
  - Part of a method's name works too, so `ItemStack#damage` lists every method with "damage" in its name.
  - Click a method to see its calls, fields and fixed values. Click any of those, or `[before]`, `[after]` and `[replace]`, to copy a ready-made script for that hook.
  - The copied script has two parts, one for each folder. The comments say which goes where, and what type of value you get.
  - Click a field in a class to copy how to read it in an event.
- `/modmodifications status` shows whether each hook was applied, skipped (and why), or is waiting for the game to use that class.
- `/modmodifications warnings` lists mistakes found in your scripts, with the line they're on.

## Safety

**Only use scripts and modpacks you trust.** Scripts can change how any other mod behaves, which is enough to break a world.

To help keep scripts inside the game, some things are blocked:

- **Files, programs and the internet:** hooks and `event.access` won't hand over the Java objects used to reach them, not even inside a list, map or array. A hook that would is skipped with a warning.
- **KubeJS's blocked classes:** `event.access` can't open them either.
- **KubeJS, Rhino and this mod:** scripts can't modify them, so they can't turn these checks off.
- **Launch scripts:** files in `mod_modifications` can only set up hooks. They can't use Java classes, load other scripts or close the game.

These checks lower the risk, but they can't make an untrusted script safe.

## Limits

- Text joined with `+` in the mod's code usually can't be matched by `constant` or `replace`. `find` lists what can.

- Hooks only fire on the main server and client threads, not during world generation.
- Server scripts handle the server side, client scripts the client side. Startup scripts see both.
- Hooks can't add new screens, fields or blocks.
- The `mod_modifications` folder supports `const`, `let`, arrow functions and template strings, but not every newer JavaScript feature. It can't use Java classes.
- Hooks depend on the other mod's code, so check them after updating that mod.

## Mistakes in scripts

A mistake never stops the game from loading. The hook or `modify` block it's in is skipped, and everything else still works. A syntax error skips the whole file.

- Operators get a message in chat when they join. Click it, or run `/modmodifications warnings`, to see what's wrong.
- Mistakes found while playing, such as a value of the wrong type, show in chat straight away. `/reload` clears them, and they come back if they're not fixed.
- Everything is also in `logs/kubejs/startup.log` or `logs/latest.log`.
- KubeJS's `hideServerScriptErrors` setting hides the chat messages too.

## Building and testing

- `gradlew build` makes the jar in `build/libs` and runs the quick self-check.
- `gradlew runGameTestServer` tests the built jar in a real server with KubeJS and AE2.
- `gradlew runClientTest` opens a game window for about half a minute, clicks through the condenser's modes and closes itself.
- Both run in `run/`, set `modModificationsRunDir` in your own `~/.gradle/gradle.properties` to use another folder.
