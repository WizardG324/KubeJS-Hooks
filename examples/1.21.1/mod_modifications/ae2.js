// Where to hook in, read while the game launches, so changes here need a full restart

// Items from hoppers, pipes and by hand
ModModifications.modify('appeng.blockentity.misc.CondenserBlockEntity$CondenseItemHandler', cls => {
    cls.method('insertItem').call('addPower', 'ae2:condenser_item')
    cls.method('setItemDirect').call('addPower', 'ae2:condenser_item')
})

// Fluids from pipes and tanks
ModModifications.modify('appeng.blockentity.misc.CondenserBlockEntity$FluidHandler', cls => {
    cls.method('fill').call('addPower', 'ae2:condenser_fluid')
})

// Anything from an ME system, such as a storage bus
ModModifications.modify('appeng.blockentity.misc.CondenserMEStorage', cls => {
    cls.method('insert').call('addPower', 'ae2:condenser_me')
})
