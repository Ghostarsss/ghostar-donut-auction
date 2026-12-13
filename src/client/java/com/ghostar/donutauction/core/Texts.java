package com.ghostar.donutauction.core;

import com.ghostar.donutauction.config.AuctionConfig;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * mod 自带的中英双语文案。界面语言由设置里的 language 决定（默认英文），
 * 独立于游戏语言。lang/*.json 保留给按键设置里的按键名使用。
 */
public final class Texts {

    private static final Map<String, String> EN = Map.ofEntries(
            Map.entry("ghostar-donut-auction.checking",
                    "§eDonut Auction: checking AH for %s ..."),
            Map.entry("ghostar-donut-auction.listing",
                    "Listing %s on AH: /ah sell %s"),
            Map.entry("ghostar-donut-auction.not_found",
                    "No %s with equal-or-better enchantments on AH, not listing"),
            Map.entry("ghostar-donut-auction.empty_hand",
                    "§cDonut Auction: hold the item to sell in your main hand first"),
            Map.entry("ghostar-donut-auction.cancelled",
                    "§eDonut Auction: cancelled"),
            Map.entry("ghostar-donut-auction.gui_timeout",
                    "§cDonut Auction: AH did not open, not listing %s"),
            Map.entry("ghostar-donut-auction.too_cheap",
                    "§cDonut Auction: reference price %s is not above the undercut, "
                            + "not listing (lower it in Shift+M settings)"),
            Map.entry("ghostar-donut-auction.hand_changed",
                    "§cDonut Auction: main-hand item changed, not listing"),
            Map.entry("ghostar-donut-auction.direct_sell",
                    "Reference price $%s under 10k, selling %s via /sell instead"),
            Map.entry("ghostar-donut-auction.direct_sell_done",
                    "Sold %s via /sell"),
            Map.entry("ghostar-donut-auction.direct_sell_failed",
                    "§cDonut Auction: /sell did not sell %s, item kept"),
            Map.entry("ghostar-donut-auction.screen.settings",
                    "Donut Auction Settings"),
            Map.entry("ghostar-donut-auction.screen.hint",
                    "Press M to list the main-hand item"),
            Map.entry("ghostar-donut-auction.screen.back", "Back"),
            Map.entry("ghostar-donut-auction.settings.language",
                    "Language: English"),
            Map.entry("ghostar-donut-auction.settings.auction_undercut_m",
                    "AH undercut (m): %sm")
    );

    private static final Map<String, String> ZH = Map.ofEntries(
            Map.entry("ghostar-donut-auction.checking",
                    "§eDonut 拍卖：正在拍卖行查 %s …"),
            Map.entry("ghostar-donut-auction.listing",
                    "拍卖上架 %s：/ah sell %s"),
            Map.entry("ghostar-donut-auction.not_found",
                    "拍卖行没找到附魔不比咱们差的 %s，不上架"),
            Map.entry("ghostar-donut-auction.empty_hand",
                    "§cDonut 拍卖：先把要卖的物品拿在主手"),
            Map.entry("ghostar-donut-auction.cancelled",
                    "§eDonut 拍卖：已取消"),
            Map.entry("ghostar-donut-auction.gui_timeout",
                    "§cDonut 拍卖：拍卖行打不开，%s 不上架"),
            Map.entry("ghostar-donut-auction.too_cheap",
                    "§cDonut 拍卖：参考价 %s 不高于压价，不上架"
                            + "（可在 Shift+M 设置里调小压价）"),
            Map.entry("ghostar-donut-auction.hand_changed",
                    "§cDonut 拍卖：主手物品已变化，不上架"),
            Map.entry("ghostar-donut-auction.direct_sell",
                    "参考价 $%s 不到 10k，改用 /sell 直接出售 %s"),
            Map.entry("ghostar-donut-auction.direct_sell_done",
                    "已用 /sell 出售 %s"),
            Map.entry("ghostar-donut-auction.direct_sell_failed",
                    "§cDonut 拍卖：/sell 没卖掉 %s，物品还在"),
            Map.entry("ghostar-donut-auction.screen.settings",
                    "Donut 拍卖设置"),
            Map.entry("ghostar-donut-auction.screen.hint",
                    "按 M 上架主手物品"),
            Map.entry("ghostar-donut-auction.screen.back", "返回"),
            Map.entry("ghostar-donut-auction.settings.language",
                    "语言：中文"),
            Map.entry("ghostar-donut-auction.settings.auction_undercut_m",
                    "拍卖压价(m级)：%sm")
    );

    /** 按当前界面语言取文案，%s 依次用 args 填充。 */
    public static MutableComponent t(String key, Object... args) {
        Map<String, String> table = AuctionConfig.INSTANCE.isChinese() ? ZH : EN;
        String text = table.getOrDefault(key, EN.getOrDefault(key, key));
        for (Object arg : args) {
            String value = arg instanceof Component component
                    ? component.getString()
                    : String.valueOf(arg);
            text = text.replaceFirst("%s",
                    java.util.regex.Matcher.quoteReplacement(value));
        }
        return Component.literal(text);
    }

    private Texts() {
    }
}
