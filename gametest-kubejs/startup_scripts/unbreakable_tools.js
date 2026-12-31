// A startup script, so the server (damage) and the client (durability bar) both use it. Changes need a full restart
ModModifications.on('unbreakable_tools:damageable', event => {
    // Only looks up the tag for items that can take damage, because the game asks this a lot
    if (event.result && event.self.hasTag('c:tools')) event.result = false
})
