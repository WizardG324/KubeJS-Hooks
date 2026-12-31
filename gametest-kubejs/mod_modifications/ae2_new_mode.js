// Gives the Matter Condenser a new mode that makes nether stars. Changes here need a full restart

// The new mode. AE2's button and saves pick it up on their own
ModModifications.modify('appeng.api.config.CondenserOutput', cls => cls.addEnumValue('NETHER_STAR'))

// What it makes, see server_scripts
ModModifications.modify('appeng.blockentity.misc.CondenserBlockEntity', cls => {
    cls.method('getOutput').after('ae2:condenser_output')
})

// How the button looks, see client_scripts
ModModifications.modify('appeng.client.gui.widgets.SettingToggleButton', cls => {
    cls.method('getItemOverlay').after('ae2:mode_icon')
    cls.method('getTooltipMessage').after('ae2:mode_tooltip')
})
