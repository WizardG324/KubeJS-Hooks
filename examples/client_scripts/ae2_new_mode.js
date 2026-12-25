// AE2 uses this button class for all its settings, so check which value it's showing
const isNewMode = event => String(event.access(event.self).get('currentValue')) == 'NETHER_STAR'

ModModifications.on('ae2:mode_icon', event => {
    if (isNewMode(event)) event.result = Item.of('minecraft:nether_star').item
})

ModModifications.on('ae2:mode_tooltip', event => {
    if (isNewMode(event)) event.result = [Component.translatable('gui.tooltips.ae2.CondenserOutput'), Component.literal('Condense Into Nether Stars\n4096 per item')]
})
