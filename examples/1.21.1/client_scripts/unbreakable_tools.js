ItemEvents.modifyTooltips(event => {
    event.modifyAll(tooltip => tooltip.dynamic('unbreakable_tools'))
})

ItemEvents.dynamicTooltips('unbreakable_tools', event => {
    const item = event.item

    // Skips tools that never had durability, and ones the game already calls unbreakable
    if (item.maxDamage > 0 && item.hasTag('c:tools') && !item.has('minecraft:unbreakable')) {
        event.add(Component.translatable('item.unbreakable').blue())
    }
})
