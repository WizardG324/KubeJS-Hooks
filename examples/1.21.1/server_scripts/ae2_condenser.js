// How much each item or fluid is worth compared to normal (an item is 1, a bucket is 8), changes only need /reload
const CONDENSER_VALUES = {
    'minecraft:diamond': 9,
    'minecraft:lava': 2
}

const condenserValue = id => CONDENSER_VALUES[String(id)] ?? 1

ModModifications.on('ae2:condenser_item', event => {
    event.args[0] *= condenserValue(event.methodArgs[1].id)
})

ModModifications.on('ae2:condenser_fluid', event => {
    event.args[0] *= condenserValue(event.methodArgs[0].fluid.id)
})

ModModifications.on('ae2:condenser_me', event => {
    event.args[0] *= condenserValue(event.methodArgs[0].id)
})
