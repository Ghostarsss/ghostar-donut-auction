package com.ghostar.donutauction.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 配置：界面语言与拍卖压价，存在 Fabric 配置目录
 * {@code config/ghostar-donut-auction.properties}，改动立即落盘。
 */
public final class AuctionConfig {

    public static final AuctionConfig INSTANCE = new AuctionConfig();

    /** 界面语言：en = English（默认），zh = 中文。独立于游戏语言。 */
    public String language = "en";
    /** 拍卖上架压价（k）：参考价不到 1m 时按 拍卖价 - 这个数 上架。默认 3k。 */
    public int auctionUndercutK = 3;
    /** 参考价到 m 级别时的压价（0.1m 为单位）：默认 1 = 0.1m。 */
    public int auctionUndercutTenthsM = 1;

    public boolean isChinese() {
        return "zh".equals(language);
    }

    private Path file() {
        return FabricLoader.getInstance().getConfigDir()
                .resolve("ghostar-donut-auction.properties");
    }

    public void load() {
        Path path = file();
        if (!Files.exists(path)) {
            save();
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
        } catch (IOException e) {
            System.err.println("[GhostarDonutAuction] Failed to load config: " + e.getMessage());
            return;
        }
        language = "zh".equals(props.getProperty("language", "en")) ? "zh" : "en";
        try {
            auctionUndercutK = Math.max(0, Integer.parseInt(
                    props.getProperty("auction_undercut_k", "3")));
        } catch (NumberFormatException ignored) {
            auctionUndercutK = 3;
        }
        try {
            auctionUndercutTenthsM = Math.max(0, Integer.parseInt(
                    props.getProperty("auction_undercut_m_tenths", "1")));
        } catch (NumberFormatException ignored) {
            auctionUndercutTenthsM = 1;
        }
    }

    public void save() {
        Properties props = new Properties();
        props.setProperty("language", language);
        props.setProperty("auction_undercut_k", Integer.toString(auctionUndercutK));
        props.setProperty("auction_undercut_m_tenths",
                Integer.toString(auctionUndercutTenthsM));
        try {
            Files.createDirectories(file().getParent());
            try (OutputStream out = Files.newOutputStream(file())) {
                props.store(out, "Ghostar Donut Auction settings");
            }
        } catch (IOException e) {
            System.err.println("[GhostarDonutAuction] Failed to save config: " + e.getMessage());
        }
    }

    private AuctionConfig() {
    }
}
