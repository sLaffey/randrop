package dev.laffey.randrop;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RandDrop implements ModInitializer {
    public static final String MOD_ID = "randrop";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        RandDropConfig.reload();
        RandDropCommand.register();
        LOGGER.info("RandDrop initialized");
    }
}
