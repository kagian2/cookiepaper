package org.dreeam.leaf.config.modules.network;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// CookiePaper - send finished packets earlier, keep the line free for combat packets
public class LowerLatency extends ConfigModule {

    public String basePath() {
        return ConfigCategory.NETWORK.basePath() + ".lower-latency";
    }

    public static boolean flushAfterTracker = true;
    public static boolean holdChunksOnFullLink = true;

    @Override
    public void onLoaded() {
        flushAfterTracker = globalConfig.getBoolean(basePath() + ".flush-after-tracker", flushAfterTracker,
            "Sends movement, hit and block packets as soon as the entity tracker of a world is done, instead of at the end of the tick. Packets and their order stay the same.");
        holdChunksOnFullLink = globalConfig.getBoolean(basePath() + ".hold-chunks-on-full-link", holdChunksOnFullLink,
            "Sends no new chunks to a player while data of the previous tick is still waiting for their connection, so movement and hits do not queue behind chunks on slow connections.");
    }
}
