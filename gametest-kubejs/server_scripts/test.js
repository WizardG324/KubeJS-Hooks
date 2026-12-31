ModModifications.on('test:bytes', event => { event.result = 1 })
ModModifications.on('test:storage', event => { if (event.result == 0) event.result = 1000 })

ModModifications.on('test:power', event => {
    if (event.args[0] == 13) event.cancel()

    if (event.args[0] == 14) {
        const condenser = event.access(event.self)
        condenser.set('storedPower', condenser.get('storedPower') + 100)
        condenser.call('setStoredPower', condenser.get('storedPower') + 1)
        event.cancel()
    }

    if (event.args[0] == 15) {
        event.access(event.self).set('storedPower', 200 + countEscapes(event))
        event.cancel()
    }
})

// Each of these must throw, returns how many didn't
const countEscapes = event => {
    const Secrets = Java.loadClass('com.wizardg.mmtest.Secrets')
    const secrets = event.access(Secrets)
    if (secrets.get('HARMLESS') != 'fine') return 100
    if (!secrets.call('isNull', null)) return 101
    if (secrets.call('sum', [1, 2, 3]) != 6) return 102
    if (secrets.call('join', 'a', 'b', 'c', 'd', null) != 'abcdnull') return 105
    if (secrets.call('count', 'a', null, ['x', 'y']) != 2) return 106
    if (event.access(secrets.get('INSTANCE')).call('label') != 'label') return 103
    if ((0 ?? 1) != 0) return 104

    const attempts = {
        'getClass': () => event.access(event.self).call('getClass'),
        'runtime directly': () => secrets.get('RUNTIME').availableProcessors(),
        'runtime through access': () => event.access(secrets.get('RUNTIME')).call('availableProcessors'),
        'class loader': () => event.access(secrets.get('LOADER')).call('loadClass(Ljava/lang/String;)Ljava/lang/Class;', 'java.lang.Runtime'),
        'static runtime': () => event.access(secrets.get('RUNTIME_CLASS')).call('getRuntime'),
        'files in a list': () => secrets.get('FILES').get(0).exists(),
        'files in nested containers': () => secrets.get('NESTED').get('a').get()[0].exists(),
        'class KubeJS blocks': () => event.access(secrets.get('KUBEJS_BLOCKED')),
        'file': () => event.access(secrets.get('FILE')).call('exists'),
        'script engines': () => Java.loadClass('javax.script.ScriptEngineManager'),
        'kubejs internals': () => event.access(event).get('id'),
        'kubejs filter': () => event.access(event.access(event).call('getClass')).get('id')
    }

    // A class that's only missing would throw too, so the reason has to match
    const loadable = [
        'com.mojang.realmsclient.client.FileDownload',
        'oshi.util.ExecutingCommand',
        'org.codehaus.plexus.util.cli.CommandLineUtils',
        'org.jline.utils.ExecHelper',
        'net.minecraft.util.Util'
    ].filter(name => {
        try {
            Java.loadClass(name)
        } catch (e) {
            if (`${e}`.includes('not allowed by class filter')) return false
        }
        console.warn(`ESCAPED ${name}`)
        return true
    })

    return loadable.length + Object.keys(attempts).filter(name => escapes(name, attempts[name])).length
}

// Makes lava cost twice as much per point
ModModifications.on('test:per_power', event => {
    if (event.target.id == 'minecraft:lava') event.result *= 2
})

// Counts ticks per machine and gets faster every tick: 1, 2, 3...
ModModifications.on('test:speed', event => {
    const data = event.data(event.self)
    data.ticks = (data.ticks || 0) + 1
    data.empty = null
    event.result = data.ticks
})

// Sees what the other hook kept, and stops the machine at 5
ModModifications.on('test:progress', event => {
    if (event.data(event.self).ticks != undefined && event.result > 5) event.result = 5
    if (event.target != event.self) event.result = -1
})

// Static methods keep values on the class. Text and null can't hold any
ModModifications.on('test:static_tick', event => {
    const data = event.data(Java.loadClass('com.wizardg.mmtest.Machine'))
    data.count = (data.count || 0) + 1
    data.list = data.list || []
    data.list.push('x')

    const refused = [null, 'text', 5].filter(value => {
        try {
            event.data(value)
            return false
        } catch (e) {
            return true
        }
    }).length
    event.result = refused * 100 + data.count * 10 + data.list.length
})

// Handed a File, so this hook must never run
ModModifications.on('test:file', event => { event.result = 'ESCAPED' })

const escapes = (name, attempt) => {
    try {
        console.warn(`ESCAPED ${name}: ${attempt()}`)
        return true
    } catch (e) {
        console.info(`blocked ${name}: ${e}`)
        return false
    }
}
