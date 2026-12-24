package com.dchebakov.fiskcompanions.debug.asm;

import java.util.Map;

import cpw.mods.fml.relauncher.IFMLLoadingPlugin;

/**
 * Dev-only, active only in self-test launches ({@code -Dfml.coreMods.load=...}, set by {@code -PfcSelftest}): the jar's
 * manifest doesn't name it, so a real game never loads it. See {@link FastScriptsTransformer}.
 */
@IFMLLoadingPlugin.MCVersion("1.7.10")
@IFMLLoadingPlugin.TransformerExclusions("com.dchebakov.fiskcompanions.debug.asm")
public class FastScriptsPlugin implements IFMLLoadingPlugin {

    @Override
    public String[] getASMTransformerClass() {
        return new String[] { "com.dchebakov.fiskcompanions.debug.asm.FastScriptsTransformer" };
    }

    @Override
    public String getModContainerClass() {
        return null;
    }

    @Override
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {}

    @Override
    public String getAccessTransformerClass() {
        return null;
    }
}
