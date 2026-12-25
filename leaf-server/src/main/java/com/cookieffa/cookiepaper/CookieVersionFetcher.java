package com.cookieffa.cookiepaper;

import com.destroystokyo.paper.util.VersionFetcher;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Names the page with new CookiePaper versions. It does not go online: CookiePaper builds cannot be compared with
 * the builds of Paper or Leaf.
 */
public final class CookieVersionFetcher implements VersionFetcher {

    public static final String DOWNLOAD_PAGE = "https://cookiepaper.vercel.app";

    @Override
    public long getCacheTime() {
        return 720000;
    }

    @Override
    public Component getVersionMessage() {
        return Component.text("New versions: ").append(Component.text(DOWNLOAD_PAGE, NamedTextColor.GOLD).clickEvent(ClickEvent.openUrl(DOWNLOAD_PAGE)));
    }
}
