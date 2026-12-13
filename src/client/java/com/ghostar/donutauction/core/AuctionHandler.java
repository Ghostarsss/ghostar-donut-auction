package com.ghostar.donutauction.core;

import com.ghostar.donutauction.config.AuctionConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * Donut 拍卖行自动上架主手物品（按 M 触发，逻辑与 Ghostar AutoFish 的
 * 拍卖上架一致，推广到任意物品）：
 * <ol>
 *   <li>用主手物品的英文注册表名发送 {@code /ah <english_item_name>}，
 *       如 {@code /ah diamond_sword}、{@code /ah fishing_rod}；
 *       中文客户端查的也是英文名；</li>
 *   <li>在拍卖行界面按顺序找同物品、同数量的商品。有附魔时比附魔：
 *       咱们有的附魔它全有且等级不低（可以多出别的附魔、等级更高），
 *       第一个这样的就按它的价；缺一种或有一种等级更低就跳过。
 *       不看耐久、不看消失诅咒；药水内容、盔甲纹饰、潜影盒内容等
 *       决定物品种类的组件必须一致。本页没有就点右下角格子翻下一页；
 *       <b>绝不左击商品本身</b>（那会买下来）；</li>
 *   <li>读商品 lore 最后一行的拍卖价（$ 开头），关闭界面，再次确认主手
 *       还是要卖的那件后发送 {@code /ah sell <拍卖价 - 压价>}。</li>
 * </ol>
 * 翻完所有页没找到、界面打不开、价格读不到或不高于压价时直接放弃上架。
 * 网不好时拍卖行界面等 20 秒，还没开就重发一次再等 20 秒。
 */
public final class AuctionHandler {

    public static final AuctionHandler INSTANCE = new AuctionHandler();

    private enum Phase {
        SEND_AH, WAIT_GUI, SCAN_PAGE, WAIT_PAGE, CLOSE_GUI, SEND_SELL
    }

    private static final int MAX_PAGES = 30;
    private static final Pattern PRICE_PATTERN =
            Pattern.compile("\\$\\s*([0-9][0-9,]*\\.?[0-9]*)\\s*([kKmMbB]?)");

    /**
     * 决定物品种类/价值的组件：咱们这件带了哪种，商品就必须带同一种且相等，
     * 免得拿治疗药水去比水瓶的价、拿装满的潜影盒去比空盒的价。
     * 附魔单独比（可以更好），耐久和 lore（拍卖价写在 lore 里）不比。
     */
    private static final DataComponentType<?>[] VARIANT_COMPONENTS = {
            DataComponents.POTION_CONTENTS,
            DataComponents.TRIM,
            DataComponents.BANNER_PATTERNS,
            DataComponents.PROVIDES_BANNER_PATTERNS,
            DataComponents.FIREWORKS,
            DataComponents.FIREWORK_EXPLOSION,
            DataComponents.PROFILE,
            DataComponents.INSTRUMENT,
            DataComponents.JUKEBOX_PLAYABLE,
            DataComponents.ENTITY_DATA,
            DataComponents.BUCKET_ENTITY_DATA,
            DataComponents.BLOCK_ENTITY_DATA,
            DataComponents.CONTAINER,
            DataComponents.BUNDLE_CONTENTS,
            DataComponents.CHARGED_PROJECTILES,
            DataComponents.WRITTEN_BOOK_CONTENT,
            DataComponents.WRITABLE_BOOK_CONTENT,
            DataComponents.CUSTOM_DATA,
            DataComponents.BLOCK_STATE,
            DataComponents.BASE_COLOR,
            DataComponents.NOTE_BLOCK_SOUND,
    };

    private boolean running;
    private Phase phase = Phase.SEND_AH;
    private int timer;
    private ItemStack target = ItemStack.EMPTY;
    private String query = "";
    private Map<String, Integer> targetEnchants = Map.of();
    private int page;
    private int ahRetries;
    private String pageSignature = "";
    private long sellPriceDollars = -1;
    private String referencePriceLabel = "";

    public boolean isRunning() {
        return running;
    }

    /** 主手物品的英文名（注册表 id 路径），如 diamond_sword。 */
    public static String englishName(ItemStack stack) {
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id == null ? "" : id.getPath();
    }

    /** 按 M：以当前主手物品为目标开始查价上架。 */
    public void start(Minecraft client) {
        ItemStack hand = client.player.getMainHandItem();
        if (hand.isEmpty()) {
            client.player.sendOverlayMessage(
                    Texts.t("ghostar-donut-auction.empty_hand"));
            return;
        }
        query = englishName(hand);
        if (query.isEmpty()) {
            return;
        }
        target = hand.copy();
        targetEnchants = comparableEnchants(hand);
        phase = Phase.SEND_AH;
        timer = 5;
        page = 0;
        ahRetries = 0;
        pageSignature = "";
        sellPriceDollars = -1;
        referencePriceLabel = "";
        running = true;
        client.player.sendOverlayMessage(
                Texts.t("ghostar-donut-auction.checking", query));
    }

    /** 再次按 M 或手动关掉拍卖行界面时取消，绝不继续上架。 */
    public void cancel(Minecraft client) {
        if (!running) {
            return;
        }
        if (guiOpen(client)) {
            client.player.closeContainer();
        }
        running = false;
        target = ItemStack.EMPTY;
        client.player.sendOverlayMessage(
                Texts.t("ghostar-donut-auction.cancelled"));
    }

    /** 断线/退出世界时复位，不带状态进下一个服务器。 */
    public void reset() {
        running = false;
        target = ItemStack.EMPTY;
    }

    public void tick(Minecraft client) {
        if (!running || client.player == null) {
            return;
        }
        switch (phase) {
            case SEND_AH -> sendAh(client);
            case WAIT_GUI -> waitGui(client);
            case SCAN_PAGE -> scanPage(client);
            case WAIT_PAGE -> waitPage(client);
            case CLOSE_GUI -> closeGui(client);
            case SEND_SELL -> sendSell(client);
        }
    }

    private void sendAh(Minecraft client) {
        if (--timer > 0) {
            return;
        }
        client.player.connection.sendCommand("ah " + query);
        phase = Phase.WAIT_GUI;
        // 网不好时拍卖行打开得慢：等 20 秒，还没开就重发一次再等 20 秒
        timer = 400;
    }

    private void waitGui(Minecraft client) {
        if (guiOpen(client)) {
            int chestSize = client.player.containerMenu.slots.size() - 36;
            if (chestSize >= 9) {
                phase = Phase.SCAN_PAGE;
                timer = 15;
                return;
            }
        }
        if (--timer <= 0) {
            if (ahRetries < 1) {
                ahRetries++;
                phase = Phase.SEND_AH;
                timer = 5;
                return;
            }
            client.player.sendOverlayMessage(
                    Texts.t("ghostar-donut-auction.gui_timeout", query));
            finish();
        }
    }

    /** 扫描当前页：只读不点。找到合适的商品就读价；没找到点右下角翻页。 */
    private void scanPage(Minecraft client) {
        if (--timer > 0) {
            return;
        }
        if (!guiOpen(client)) {
            // 界面被手动关掉 = 取消本次上架
            cancel(client);
            return;
        }
        int chestSize = client.player.containerMenu.slots.size() - 36;
        for (int slot = 0; slot < chestSize; slot++) {
            ItemStack stack = client.player.containerMenu.getSlot(slot).getItem();
            if (!isComparableListing(stack)) {
                continue;
            }
            long price = parsePrice(stack);
            if (price <= 0) {
                continue;
            }
            AuctionConfig config = AuctionConfig.INSTANCE;
            long undercut;
            if (price >= 1_000_000_000L) {
                undercut = config.auctionUndercutTenthsM * 100_000_000L;
            } else if (price >= 1_000_000L) {
                undercut = config.auctionUndercutTenthsM * 100_000L;
            } else {
                undercut = config.auctionUndercutK * 1000L;
            }
            sellPriceDollars = price - undercut;
            referencePriceLabel = formatAmount(price);
            phase = Phase.CLOSE_GUI;
            timer = 5;
            return;
        }
        // 本页没有：点右下角格子翻下一页（只点翻页格，绝不点商品）
        if (page >= MAX_PAGES) {
            notFound(client);
            return;
        }
        pageSignature = signature(client);
        client.gameMode.handleContainerInput(
                client.player.containerMenu.containerId,
                chestSize - 1, 0, ContainerInput.PICKUP, client.player);
        page++;
        phase = Phase.WAIT_PAGE;
        timer = 40;
    }

    private void waitPage(Minecraft client) {
        if (!guiOpen(client)) {
            cancel(client);
            return;
        }
        if (--timer > 0) {
            return;
        }
        if (signature(client).equals(pageSignature)) {
            // 翻页后内容没变：已经是最后一页，没找到合适的商品
            notFound(client);
            return;
        }
        phase = Phase.SCAN_PAGE;
        timer = 5;
    }

    private void closeGui(Minecraft client) {
        if (--timer > 0) {
            return;
        }
        if (guiOpen(client)) {
            client.player.closeContainer();
        }
        phase = Phase.SEND_SELL;
        timer = 10;
    }

    private void sendSell(Minecraft client) {
        if (--timer > 0) {
            return;
        }
        if (sellPriceDollars <= 0) {
            client.player.sendOverlayMessage(Texts.t(
                    "ghostar-donut-auction.too_cheap", referencePriceLabel));
            finish();
            return;
        }
        // 上架前最后确认：主手必须还是要卖的那件，卖错比不卖严重
        if (!isTarget(client.player.getMainHandItem())) {
            client.player.sendOverlayMessage(
                    Texts.t("ghostar-donut-auction.hand_changed"));
            finish();
            return;
        }
        String amount = formatAmount(sellPriceDollars);
        client.player.sendOverlayMessage(Texts.t(
                "ghostar-donut-auction.listing", query, amount));
        client.player.connection.sendCommand("ah sell " + amount);
        finish();
    }

    private void notFound(Minecraft client) {
        client.player.sendOverlayMessage(
                Texts.t("ghostar-donut-auction.not_found", query));
        finish(client);
    }

    private void finish(Minecraft client) {
        if (guiOpen(client)) {
            client.player.closeContainer();
        }
        finish();
    }

    private void finish() {
        running = false;
        target = ItemStack.EMPTY;
    }

    private boolean guiOpen(Minecraft client) {
        return client.gui.screen() instanceof AbstractContainerScreen
                && client.player.containerMenu != client.player.inventoryMenu;
    }

    /** 主手还是不是要卖的那件：同物品、同数量、同耐久、同附魔、同种类组件。 */
    private boolean isTarget(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getItem() == target.getItem()
                && stack.getCount() == target.getCount()
                && stack.getDamageValue() == target.getDamageValue()
                && Enchants.of(stack).equals(Enchants.of(target))
                && sameVariant(stack, target);
    }

    /**
     * 商品能不能拿来比价：同物品、同数量、种类组件一致，
     * 且附魔不比咱们差（没附魔的物品这一条自动成立）。
     */
    private boolean isComparableListing(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getItem() == target.getItem()
                && stack.getCount() == target.getCount()
                && sameVariant(stack, target)
                && atLeastAsGood(comparableEnchants(stack), targetEnchants);
    }

    /** 咱们这件带了的种类组件，商品必须带同一种且相等。 */
    private static boolean sameVariant(ItemStack candidate, ItemStack ours) {
        for (DataComponentType<?> type : VARIANT_COMPONENTS) {
            Object oursValue = ours.get(type);
            if (oursValue != null && !Objects.equals(oursValue, candidate.get(type))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 商品附魔是不是不比咱们的差：咱们有的每种附魔，商品都有且等级不低。
     * 商品可以多出别的附魔或等级更高（比咱们的好也算，按它的价上架）；
     * 缺一种或有一种等级更低就不算，继续往下找。
     */
    private static boolean atLeastAsGood(Map<String, Integer> candidate,
                                         Map<String, Integer> ours) {
        for (Map.Entry<String, Integer> entry : ours.entrySet()) {
            if (candidate.getOrDefault(entry.getKey(), 0) < entry.getValue()) {
                return false;
            }
        }
        return true;
    }

    /** 可比较的附魔表：去掉消失诅咒（不看它）。 */
    private static Map<String, Integer> comparableEnchants(ItemStack stack) {
        Map<String, Integer> enchants = new HashMap<>(Enchants.of(stack));
        enchants.remove("vanishing_curse");
        return enchants;
    }

    /** 读商品 lore 最后一行的拍卖价（$ 开头，支持 k/m/b 后缀），读不到返回 -1。 */
    private static long parsePrice(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null || lore.lines().isEmpty()) {
            return -1;
        }
        String lastLine = lore.lines().get(lore.lines().size() - 1).getString();
        Matcher matcher = PRICE_PATTERN.matcher(lastLine);
        if (!matcher.find()) {
            return -1;
        }
        try {
            double value = Double.parseDouble(matcher.group(1).replace(",", ""));
            long multiplier = switch (matcher.group(2).toLowerCase()) {
                case "k" -> 1_000L;
                case "m" -> 1_000_000L;
                case "b" -> 1_000_000_000L;
                default -> 1L;
            };
            return Math.round(value * multiplier);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * 上架金额写法：到百万必须写 m 且向下取整到 0.1m（如 1234k 写成 1.2m，
     * 不能写 1234k），到十亿同理写 b 向下取整到 0.1b；
     * 不到百万整千写成 43k，其余写完整数字。
     */
    private static String formatAmount(long dollars) {
        if (dollars >= 1_000_000_000L) {
            long tenths = dollars / 100_000_000L;
            return tenths % 10 == 0
                    ? (tenths / 10) + "b"
                    : (tenths / 10) + "." + (tenths % 10) + "b";
        }
        if (dollars >= 1_000_000L) {
            long tenths = dollars / 100_000L;
            return tenths % 10 == 0
                    ? (tenths / 10) + "m"
                    : (tenths / 10) + "." + (tenths % 10) + "m";
        }
        return dollars % 1000 == 0 ? (dollars / 1000) + "k" : Long.toString(dollars);
    }

    /** 当前页内容指纹，用来判断翻页后内容变没变。 */
    private String signature(Minecraft client) {
        StringBuilder sb = new StringBuilder();
        int size = client.player.containerMenu.slots.size() - 36;
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = client.player.containerMenu.getSlot(slot).getItem();
            sb.append(stack.isEmpty() ? "-" : stack.getItem().getDescriptionId()
                    + "x" + stack.getCount()
                    + comparableEnchants(stack) + parsePrice(stack)).append(';');
        }
        return sb.toString();
    }

    private AuctionHandler() {
    }
}
