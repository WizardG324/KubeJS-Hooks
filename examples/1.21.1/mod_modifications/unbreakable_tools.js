// Stops tools from taking damage. Changes here need a full restart

// Everything that wears an item down, and the durability bar, checks this first
ModModifications.modify('net.minecraft.world.item.ItemStack', cls => {
    cls.method('isDamageableItem').after('unbreakable_tools:damageable')
})
