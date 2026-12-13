package com.ghostar.donutauction;

import com.ghostar.donutauction.config.AuctionConfig;
import com.ghostar.donutauction.core.AuctionHandler;
import com.ghostar.donutauction.screen.SettingsScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/**
 * Ghostar Donut Auction 入口：按 M 把主手物品自动查价上架 Donut 拍卖行，
 * Shift+M 打开设置（压价、界面语言）。M 可在按键设置里重绑。
 * 查价进行中再按 M 取消。
 */
public class GhostarDonutAuctionClient implements ClientModInitializer {

    public static KeyMapping sellKey;

    @Override
    public void onInitializeClient() {
        AuctionConfig.INSTANCE.load();

        sellKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.ghostar-donut-auction.sell",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_M,
                KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) {
                AuctionHandler.INSTANCE.reset();
                while (sellKey.consumeClick()) {
                    // 不在世界里时按键直接丢弃，不排队到进服后误触发
                }
                return;
            }
            while (sellKey.consumeClick()) {
                if (AuctionHandler.INSTANCE.isRunning()) {
                    AuctionHandler.INSTANCE.cancel(client);
                } else if (client.gui.screen() == null) {
                    boolean shift = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                            || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
                    if (shift) {
                        client.gui.setScreen(new SettingsScreen(null));
                    } else {
                        AuctionHandler.INSTANCE.start(client);
                    }
                }
            }
            AuctionHandler.INSTANCE.tick(client);
        });
    }
}
