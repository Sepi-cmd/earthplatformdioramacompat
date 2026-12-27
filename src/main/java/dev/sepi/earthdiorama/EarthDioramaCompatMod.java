package dev.sepi.earthdiorama;

import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(EarthDioramaCompatMod.MOD_ID)
public final class EarthDioramaCompatMod {
    public static final String MOD_ID = "earthplatformdioramacompat";
    public static final Logger LOGGER = LoggerFactory.getLogger("EarthDioramaCompat");

    public EarthDioramaCompatMod() {
        LOGGER.info("Earth Platform Diorama Compat loaded");
    }
}
