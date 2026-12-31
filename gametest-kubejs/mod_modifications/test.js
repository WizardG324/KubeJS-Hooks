ModModifications.modify('appeng.blockentity.misc.CondenserBlockEntity', cls => {
    cls.method('getStorage').constant(8, 'test:bytes').after('test:storage')
    cls.method('addPower').before('test:power')
    cls.method('addPower').after('test:unheard')
    cls.method('addPower').constant(12345, 'test:nothing')
})

ModModifications.modify('appeng.blockentity.misc.CondenserBlockEntity', cls => {
    cls.method('<init>').replace(1000, 500).at(1)
})

ModModifications.modify('appeng.blockentity.misc.CondenserMEStorage', cls => {
    cls.method('insert').afterCall('getAmountPerOperation', 'test:per_power')
})

// Names that can't be a class only give a warning
;['', 'com.wizardg.mmtest.Machine;', 'com.wizardg.mmtest..Machine'].forEach(name => {
    ModModifications.modify(name, cls => cls.method('tick').before('test:bad_name'))
})

ModModifications.modify('com.wizardg.mmtest.Secrets', cls => cls.method('describe').after('test:file'))
ModModifications.modify('com.wizardg.mmtest.Machine', cls => {
    cls.method('tick').readField('globalSpeed', 'test:speed').writeField('progress', 'test:progress')
    cls.method('staticTick').after('test:static_tick')
})
// Two mistakes, the third line must still work
ModModifications.modify('com.wizardg.mmtest.Secrets', cls => {
    cls.method('describe', 'test:no_type')
    cls.method('describe')
    cls.method('describe').after('test:still_works')
})
ModModifications.modify('some.missing.Mod', cls => cls.method('a').before('test:missing'))
