// Must be refused: this would switch off KubeJS's class block list
ModModifications.modify('dev.latvian.mods.kubejs.plugin.ClassFilter', cls => {
    cls.method('isAllowed').constant(0, 'test:filter')
})
