# KubeJS: Mod Modifications

Change how other mods behave from KubeJS scripts. Minecraft 1.21.1, NeoForge, KubeJS 7.

There are two halves:

1. **`kubejs/mod_modifications/*.js`** says *where* to hook in. It's read while the game launches, so changes need a **full restart**.
2. **`ModModifications.on(...)`** in your normal scripts says *what* to do. In server scripts, changes only need **`/reload`**.

`examples/` has two working AE2 examples: custom Matter Condenser values for items and fluids, and a new condenser mode that makes nether stars.

## Where to hook in

```js
ModModifications.modify('some.mod.ClassName', cls => {
    cls.method('doThing').before('my_hook')
    cls.method('getThing').after('my_other_hook')
    cls.method('doThing').call('helper', 'my_call_hook')
    cls.method('doThing').afterCall('helper', 'my_result_hook')
    cls.method('doThing').constant(256, 'my_constant_hook')
    cls.method('<init>').replace(1000, 5000)
})
```

| Hook | Runs | Can |
|---|---|---|
| `before(id)` | before the method | change `event.args`, or `event.cancel(value)` to skip it |
| `after(id)` | when the method returns (not if a `before` hook cancelled it) | change `event.result` |
| `afterCall(name, id)` | just after that call returns (not if a `call` hook skipped it) | change `event.result` |
| `constant(value, id)` | when the method uses that fixed number or text | change `event.result` |
| `replace(value, new)` | at launch, no event needed | swap a fixed number or text; the only one that works in constructors (`<init>`) and static setup (`<clinit>`) |
| `call(name, id)` | just before the method calls `name` | change that call's `event.args`, or `event.cancel(value)` to skip it |

- `call`, `afterCall`, `constant` and `replace` affect every match in the method. Add `.at(2)` straight after one to change only the 2nd match: `cls.method('fill').replace(1000, 500).at(2)`. `find` shows how many there are, like `1000 (x3)`.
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

`event.self` is the object the method belongs to. `call` and `afterCall` hooks also have `event.methodArgs` (the surrounding method's values) and `event.target` (what the call is made on).

### Private fields and methods

```js
const machine = event.access(event.self)
machine.set('storedPower', machine.get('storedPower') + 100)
machine.call('setStoredPower', 50)
```

`event.access(...)` works on any object. Pass a class from `Java.loadClass` to reach static fields and methods.

## Commands

Both need operator permission (cheats on).

- `/modmodifications find <name>` searches mod classes by part of their name, then lists the methods. Click a method to see what it calls and which fixed values it has, then click again to copy it for a script. `Class#method` goes straight to a method.
- `/modmodifications status` shows whether each hook was applied, skipped (and why), or is waiting for the game to use that class.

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

Mistakes such as a wrong class or method name are skipped and shown as warnings in `logs/kubejs/startup.log` or `logs/latest.log`.

## Building and testing

- `gradlew build` makes the jar in `build/libs` and runs the quick self-check.
- `gradlew runGameTestServer` tests the built jar in a real server with KubeJS and AE2.
- `gradlew runClientTest` opens a game window for about half a minute, clicks through the condenser's modes and closes itself.
- Both run in `run/`, set `modModificationsRunDir` in your own `~/.gradle/gradle.properties` to use another folder.
