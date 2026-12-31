const $AE2Settings = Java.loadClass('appeng.api.config.Settings')

ModModifications.on('ae2:condenser_output', event => {
    const mode = event.self.configManager.getSetting($AE2Settings.CONDENSER_OUTPUT)
    if (String(mode) == 'NETHER_STAR') event.result = Item.of('minecraft:nether_star')
})
