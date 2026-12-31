// Where to hook in, read while the game launches, so changes here need a full restart

// Items by hand
ModModifications.modify('appeng.blockentity.misc.CondenserBlockEntity$CondenseItemHandler', cls => {
    cls.method('insertItem').call('addPower', 'ae2:condenser_item')
    cls.method('setItemDirect').call('addPower', 'ae2:condenser_item')
})

// Items and fluids from hoppers, pipes and tanks
ModModifications.modify('appeng.blockentity.misc.CondenserBlockEntity$CondenseResourceHandler', cls => {
    cls.method('insert').readField('energyFactor', 'ae2:condenser_pipe')
})

// Anything from an ME system, such as a storage bus
ModModifications.modify('appeng.blockentity.misc.CondenserMEStorage', cls => {
    cls.method('insert').call('addPower', 'ae2:condenser_me')
})
