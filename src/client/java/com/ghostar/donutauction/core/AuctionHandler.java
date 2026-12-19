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
 *       还是要卖的那件后按参考价分档处理：≥1m 减 0.1m（设置可改）、
 *       大于 300k 减 3k、100k–300k 减 2k、10k–100k 减 0.5k，
 *       发送 {@code /ah sell <拍卖价 - 压价>} 上架；
 *       不到 10k 不上架拍卖行，改走 {@code /sell} 直接出售主手这件
 *       （shift 放入售卖界面、点右下角售卖格子，其他物品不动）。</li>
 * </ol>
 * 翻完所有页没找到、界面打不开、价格读不到时直接放弃，不卖。
 * 网不好时拍卖行界面等 20 秒，还没开就重发一次再等 20 秒。
 */
public final class AuctionHandler {

    public static final AuctionHandler INSTANCE = new AuctionHandler();

    private enum Phase {
        SEND_AH, WAIT_GUI, SCAN_PAGE, WAIT_PAGE, CLOSE_GUI, SEND_SELL,
        WAIT_SELL_GUI, MOVE_TO_SELL, CLICK_SELL_SLOT, WAIT_SELL_RESULT
    }

    private static final int MAX_PAGES = 30;
    private static final Pattern PRICE_PATTERN =
            Pattern.compile("\\$\\s*([0-9][0-9,]*\\.?[0-9]*)\\s*([kKmMbB]?)");

    /**
     * 决定物品种类/价值的组件：咱们这件带了哪种，商品就必须带同一种且相等，
     * 免得拿治疗药水去比水瓶的价、拿装满的潜影盒去比空盒的价。
     * 附魔单独比（可以更好），耐久和 lore（拍卖价写在 lore 里）不比。
     * CUSTOM_DATA（服务器给装备打的自定义数据）和 CHARGED_PROJECTILES
     * （弩的装填状态）不比：它们和价值无关，却会让装备类商品全部对不上。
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
            DataComponents.WRITTEN_BOOK_CONTENT,
            DataComponents.WRITABLE_BOOK_CONTENT,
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
    /** 当前页扫到空界面的次数：商品可能还没加载完，先等一等重扫。 */
    private int emptyScans;
    private String pageSignature = "";
    private long sellPriceDollars = -1;
    private String referencePriceLabel = "";
    /** 参考价不到 10k：不走 /ah sell，改走 /sell 直接出售。 */
    private boolean directSell;
    private int sellChestSize;
    private int matchingStacksBefore;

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
        emptyScans = 0;
        pageSignature = "";
        sellPriceDollars = -1;
        referencePriceLabel = "";
        directSell = false;
        sellChestSize = 0;
        matchingStacksBefore = 0;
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
            case WAIT_SELL_GUI -> waitSellGui(client);
            case MOVE_TO_SELL -> moveToSell(client);
            case CLICK_SELL_SLOT -> clickSellSlot(client);
            case WAIT_SELL_RESULT -> waitSellResult(client);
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
        boolean anyItem = false;
        for (int slot = 0; slot < chestSize; slot++) {
            ItemStack stack = client.player.containerMenu.getSlot(slot).getItem();
            if (!stack.isEmpty()) {
                anyItem = true;
            }
            if (!isComparableListing(stack)) {
                continue;
            }
            long price = parsePrice(stack);
            if (price <= 0) {
                continue;
            }
            // 分档压价：不到 10k 不上架拍卖行，改走 /sell 直接出售
            directSell = price < 10_000L;
            sellPriceDollars = directSell ? -1 : price - undercutFor(price);
            referencePriceLabel = formatAmount(price);
            phase = Phase.CLOSE_GUI;
            timer = 5;
            return;
        }
        if (!anyItem && emptyScans < 10) {
            // 界面开了但商品还没加载出来：等半秒重扫，别急着翻页
            emptyScans++;
            timer = 10;
            return;
        }
        emptyScans = 0;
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
        if (directSell) {
            // 参考价不到 10k：不用 /ah sell，改走 /sell 直接出售主手这件
            if (!isTarget(client.player.getMainHandItem())) {
                client.player.sendOverlayMessage(
                        Texts.t("ghostar-donut-auction.hand_changed"));
                finish();
                return;
            }
            matchingStacksBefore = countMatchingStacks(client);
            client.player.sendOverlayMessage(Texts.t(
                    "ghostar-donut-auction.direct_sell",
                    referencePriceLabel, query));
            client.player.connection.sendCommand("sell");
            phase = Phase.WAIT_SELL_GUI;
            // 网不好时售卖界面打开得慢，多等一会；不重发，避免界面已开时重复发命令
            timer = 400;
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

    private void waitSellGui(Minecraft client) {
        if (guiOpen(client)) {
            sellChestSize = client.player.containerMenu.slots.size() - 36;
            if (sellChestSize >= 9) {
                phase = Phase.MOVE_TO_SELL;
                timer = 10;
                return;
            }
        }
        if (--timer <= 0) {
            client.player.sendOverlayMessage(
                    Texts.t("ghostar-donut-auction.direct_sell_failed", query));
            finish();
        }
    }

    /** 只把主手这件 shift 放入售卖界面，其他物品一律不动。 */
    private void moveToSell(Minecraft client) {
        if (--timer > 0) {
            return;
        }
        if (!guiOpen(client)) {
            cancel(client);
            return;
        }
        sellChestSize = client.player.containerMenu.slots.size() - 36;
        // 容器界面里背包区在容器格之后：先 27 格主背包，再 9 格快捷栏
        int slotId = sellChestSize + 27 + client.player.getInventory().getSelectedSlot();
        if (!isTarget(client.player.containerMenu.getSlot(slotId).getItem())) {
            client.player.sendOverlayMessage(
                    Texts.t("ghostar-donut-auction.hand_changed"));
            finish(client);
            return;
        }
        client.gameMode.handleContainerInput(
                client.player.containerMenu.containerId,
                slotId, 0, ContainerInput.QUICK_MOVE, client.player);
        phase = Phase.CLICK_SELL_SLOT;
        timer = 10;
    }

    private void clickSellSlot(Minecraft client) {
        if (--timer > 0) {
            return;
        }
        if (!guiOpen(client)) {
            cancel(client);
            return;
        }
        // 右下角售卖格子 = 容器区最后一格
        client.gameMode.handleContainerInput(
                client.player.containerMenu.containerId,
                sellChestSize - 1, 0, ContainerInput.PICKUP, client.player);
        phase = Phase.WAIT_SELL_RESULT;
        timer = 40;
    }

    private void waitSellResult(Minecraft client) {
        boolean guiClosed = !guiOpen(client);
        if (!guiClosed && --timer > 0) {
            return;
        }
        if (!guiClosed) {
            client.player.closeContainer();
        }
        // 背包里同款物品少了一组才算卖掉；没少说明没卖成，物品还在
        boolean sold = countMatchingStacks(client) < matchingStacksBefore;
        client.player.sendOverlayMessage(Texts.t(sold
                ? "ghostar-donut-auction.direct_sell_done"
                : "ghostar-donut-auction.direct_sell_failed", query));
        finish();
    }

    /** 背包里与目标完全同款（同物品/数量/耐久/附魔/种类）的组数。 */
    private int countMatchingStacks(Minecraft client) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            if (isTarget(client.player.getInventory().getItem(i))) {
                count++;
            }
        }
        return count;
    }

    /**
     * 分档压价：≥1b 按 0.1b、≥1m 按 0.1m（设置可改，默认 0.1）；
     * 大于 300k 减 3k；100k–300k 减 2k；10k–100k 减 0.5k。
     * 不到 10k 不走这里，改走 /sell 直接出售。
     */
    private static long undercutFor(long price) {
        int tenthsM = AuctionConfig.INSTANCE.auctionUndercutTenthsM;
        if (price >= 1_000_000_000L) {
            return tenthsM * 100_000_000L;
        }
        if (price >= 1_000_000L) {
            return tenthsM * 100_000L;
        }
        if (price > 300_000L) {
            return 3_000L;
        }
        if (price >= 100_000L) {
            return 2_000L;
        }
        return 500L;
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

    /**
     * 读商品 lore 里的拍卖价（$ 开头，支持 k/m/b 后缀），读不到返回 -1。
     * 扫全部 lore 行、取最后一个 $ 金额：价格行不一定在最后一行，
     * lore 格式变了也不会整批读不到价。
     */
    private static long parsePrice(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null || lore.lines().isEmpty()) {
            return -1;
        }
        String amount = null;
        String suffix = "";
        for (var line : lore.lines()) {
            Matcher m = PRICE_PATTERN.matcher(line.getString());
            while (m.find()) {
                amount = m.group(1);
                suffix = m.group(2);
            }
        }
        if (amount == null) {
            return -1;
        }
        try {
            double value = Double.parseDouble(amount.replace(",", ""));
            long multiplier = switch (suffix.toLowerCase()) {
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
