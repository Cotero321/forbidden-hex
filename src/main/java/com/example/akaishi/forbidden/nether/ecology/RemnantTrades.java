package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.List;
import java.util.Optional;

/**
 * 凋零遗民交易表（从 {@code data/forbidden_hex/engine/remnant_trades.json} 加载；离线可校验，运行期解析物品）。
 * Asset-backed currency only: no emerald/fire-charge substitution while the icon is pending.
 */
public final class RemnantTrades {
    public static final ResourceLocation CURRENCY = new ResourceLocation("forbidden_hex", "forbidden_hex_ember_gem");
    private static final ResourceLocation EMERALD = new ResourceLocation("minecraft", "emerald");
    private static final int EXPECTED_TRADES = 38;
    private static final int DEFAULT_MAX_USES = 8;
    static final int REVISION = 4;

    public enum Scope { GLOBAL, EMBER }

    public record Spec(String id, RemnantRoutine.Profession profession, Scope scope,
                       ResourceLocation inputItem, int inputCount,
                       ResourceLocation outputItem, int outputCount, int maxUses) {}

    private static final ReloadableEngineTable<List<Spec>> TABLE = ReloadableEngineRegistry.register(
            "remnant_trades", "remnant_trades.json",
            ReloadableEngineTable.SyncMode.SERVER_ONLY, true,
            (bytes, strict) -> StartupTable.parse("remnant_trades.json", bytes,
                    strict ? EXPECTED_TRADES : StartupTable.OPEN_COUNT, RemnantTrades::decode),
            List::size, null);

    private RemnantTrades() { }

    /** 离线安全的交易声明列表（不触发 Minecraft 物品注册表 Bootstrap；热重载后实时返回当前快照）。 */
    public static List<Spec> loadSpecs() { return TABLE.get(); }

    private static Spec decode(StartupTable.Row row) {
        RemnantRoutine.Profession profession = row.choice("profession", RemnantRoutine.Profession.class);
        Scope scope = row.choice("scope", Scope.class);
        ResourceLocation inputItem = row.location("input_item");
        int inputCount = row.count("input_count", 64);
        ResourceLocation outputItem = row.location("output_item");
        int outputCount = row.count("output_count", 64);
        int maxUses = row.optionalNonNegativeInt("max_uses", 64, DEFAULT_MAX_USES);
        if (maxUses < 1) throw row.invalid("max_uses", "expected integer >= 1");
        boolean inCurrency = CURRENCY.equals(inputItem);
        boolean outCurrency = CURRENCY.equals(outputItem);
        if (inCurrency == outCurrency) {
            throw row.invalid("input_item", "exactly one side of a remnant trade must be " + CURRENCY);
        }
        if (EMERALD.equals(inputItem) || EMERALD.equals(outputItem)) {
            throw row.invalid("input_item", "emerald is forbidden in remnant trades");
        }
        return new Spec(row.id(), profession, scope, inputItem, inputCount, outputItem, outputCount, maxUses);
    }

    public static Optional<Item> currency() { return BuiltInRegistries.ITEM.getOptional(CURRENCY); }

    public static MerchantOffers create(RemnantRoutine.Profession profession, Item currency) {
        MerchantOffers offers = new MerchantOffers();
        for (Spec spec : TABLE.get()) {
            if (spec.scope() == Scope.GLOBAL && spec.profession() == profession) {
                offers.add(toOffer(spec, currency));
            }
        }
        return offers;
    }

    /** Append extensions to legacy merchant NBT without resetting trades already used by the player. */
    static void extend(WitheredRemnantEntity resident, MerchantOffers saved, Item currency) {
        appendMissing(saved, create(resident.profession(), currency));
    }

    private static void appendMissing(MerchantOffers saved, MerchantOffers additions) {
        for (var offer : additions) {
            if (saved.stream().noneMatch(existing -> existing.getBaseCostA().is(offer.getBaseCostA().getItem())
                    && existing.getResult().is(offer.getResult().getItem()))) saved.add(offer);
        }
    }

    static void addLocalOffers(WitheredRemnantEntity resident, MerchantOffers saved, Item currency) {
        if (!resident.level().dimension().equals(EmberGate.EMBER)) return;
        MerchantOffers offers = new MerchantOffers();
        RemnantRoutine.Profession profession = resident.profession();
        for (Spec spec : TABLE.get()) {
            if (spec.scope() == Scope.EMBER && spec.profession() == profession) {
                offers.add(toOffer(spec, currency));
            }
        }
        appendMissing(saved, offers);
    }

    static void rotateSeed(MerchantOffers offers) {
        var crops = UpperFarmContent.CropKind.values();
        for (int i=0;i<offers.size();i++) for (int j=0;j<crops.length;j++) {
            var trade = offers.get(i);
            if (trade.getResult().is(crops[j].seed()) && currency().filter(trade.getBaseCostA()::is).isPresent()) {
                offers.set(i, offer(trade.getBaseCostA().getItem(),1,crops[(j+1)%crops.length].seed(),3));
                return;
            }
        }
    }

    private static MerchantOffer toOffer(Spec spec, Item currency) {
        Item input = CURRENCY.equals(spec.inputItem()) ? currency : resolveItem(spec.inputItem());
        Item output = CURRENCY.equals(spec.outputItem()) ? currency : resolveItem(spec.outputItem());
        return new MerchantOffer(new ItemStack(input, spec.inputCount()), new ItemStack(output, spec.outputCount()),
                spec.maxUses(), 0, 0.0F);
    }

    private static Item resolveItem(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> new IllegalStateException("Unknown remnant trade item " + id));
    }

    private static MerchantOffer offer(Item input, int amount, Item output, int count) {
        return new MerchantOffer(new ItemStack(input, amount), new ItemStack(output, count), DEFAULT_MAX_USES, 0, 0.0F);
    }
}
