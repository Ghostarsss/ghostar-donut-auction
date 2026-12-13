package com.ghostar.donutauction.screen;

import com.ghostar.donutauction.config.AuctionConfig;
import com.ghostar.donutauction.core.Texts;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;

/**
 * 设置页（Shift+M 打开）：拍卖压价（k 与 m 级）、界面语言。
 * 每一项改动立即保存，重启不丢失。
 */
public class SettingsScreen extends Screen {

    private final Screen parent;

    public SettingsScreen(Screen parent) {
        super(Texts.t("ghostar-donut-auction.screen.settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        AuctionConfig config = AuctionConfig.INSTANCE;
        int x = width / 2 - 100;
        int y = 55;
        addRenderableWidget(Button.builder(
                        Texts.t("ghostar-donut-auction.settings.auction_undercut",
                                config.auctionUndercutK), button -> {
                            config.auctionUndercutK = switch (config.auctionUndercutK) {
                                case 0 -> 1;
                                case 1 -> 2;
                                case 2 -> 3;
                                case 3 -> 5;
                                case 5 -> 10;
                                case 10 -> 20;
                                default -> 0;
                            };
                            config.save();
                            button.setMessage(Texts.t(
                                    "ghostar-donut-auction.settings.auction_undercut",
                                    config.auctionUndercutK));
                        })
                .bounds(x, y, 200, 20).build());
        y += 25;
        addRenderableWidget(Button.builder(
                        Texts.t("ghostar-donut-auction.settings.auction_undercut_m",
                                undercutMLabel(config)), button -> {
                            config.auctionUndercutTenthsM =
                                    switch (config.auctionUndercutTenthsM) {
                                        case 0 -> 1;
                                        case 1 -> 2;
                                        case 2 -> 3;
                                        case 3 -> 5;
                                        case 5 -> 10;
                                        default -> 0;
                                    };
                            config.save();
                            button.setMessage(Texts.t(
                                    "ghostar-donut-auction.settings.auction_undercut_m",
                                    undercutMLabel(config)));
                        })
                .bounds(x, y, 200, 20).build());
        y += 25;
        addRenderableWidget(Button.builder(
                        Texts.t("ghostar-donut-auction.settings.language"), button -> {
                            config.language = config.isChinese() ? "en" : "zh";
                            config.save();
                            // 重建界面，让所有文案立刻换成新语言
                            minecraft.gui.setScreen(new SettingsScreen(parent));
                        })
                .bounds(x, y, 200, 20).build());
        addRenderableWidget(Button.builder(
                        Texts.t("ghostar-donut-auction.screen.back"),
                        button -> minecraft.gui.setScreen(parent))
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    private static String undercutMLabel(AuctionConfig config) {
        int tenths = config.auctionUndercutTenthsM;
        return tenths % 10 == 0
                ? Integer.toString(tenths / 10)
                : (tenths / 10) + "." + (tenths % 10);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context,
                                   int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, -872415232);
        super.extractRenderState(context, mouseX, mouseY, delta);
        context.centeredText(font,
                Texts.t("ghostar-donut-auction.screen.settings"),
                width / 2, 15, -1);
        context.centeredText(font,
                Texts.t("ghostar-donut-auction.screen.hint"),
                width / 2, 32, -6250336);
    }
}
